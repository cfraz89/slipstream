//! SPAKE2 over edwards25519, as BoringSSL implements it (crypto/curve25519/spake25519.cc), which
//! adbd's pairing uses. Not interoperable with other SPAKE2s: the M and N points, the scalar
//! handling and the transcript are BoringSSL's.

use curve25519_dalek::edwards::{CompressedEdwardsY, EdwardsPoint};
use curve25519_dalek::scalar::Scalar;
use curve25519_dalek::constants::ED25519_BASEPOINT_POINT;
use eyre::{Result, bail, eyre};
use openssl::sha::{Sha512, sha256, sha512};

const SEED_M: &[u8] = b"edwards25519 point generation seed (M)";
const SEED_N: &[u8] = b"edwards25519 point generation seed (N)";

#[derive(Clone, Copy, PartialEq)]
#[allow(dead_code)]
pub enum Role {
    Alice,
    Bob,
}

pub struct Spake2 {
    role: Role,
    my_name: Vec<u8>,
    their_name: Vec<u8>,
    /// The private key is 8 times this.
    private: Scalar,
    password_hash: [u8; 64],
    /// The password scalar, applied to M or N's prime-order part.
    password: Scalar,
    my_msg: [u8; 32],
}

/// The first SHA-256 chain value that decodes as a point.
fn generate_point(seed: &[u8]) -> EdwardsPoint {
    let mut v = sha256(seed);
    loop {
        if let Some(p) = CompressedEdwardsY(v).decompress() {
            return p;
        }
        v = sha256(&v);
    }
}

/// `P`'s prime-order part. BoringSSL's password scalar is a multiple of eight congruent to the
/// password hash mod l, which cancels the torsion of M and N; applying the hash to the prime-order
/// part is the same point.
fn prime_part(p: EdwardsPoint) -> EdwardsPoint {
    Scalar::from(8u8).invert() * p.mul_by_cofactor()
}

fn update_with_length(sha: &mut Sha512, data: &[u8]) {
    sha.update(&(data.len() as u64).to_le_bytes());
    sha.update(data);
}

impl Spake2 {
    pub fn new(role: Role, my_name: &[u8], their_name: &[u8], password: &[u8]) -> Result<Self> {
        let mut random = [0u8; 64];
        openssl::rand::rand_bytes(&mut random)?;
        let private = Scalar::from_bytes_mod_order_wide(&random);
        let p = (private * Scalar::from(8u8)) * ED25519_BASEPOINT_POINT;

        let password_hash = sha512(password);
        let password_scalar = Scalar::from_bytes_mod_order_wide(&password_hash);
        let mine = prime_part(generate_point(if role == Role::Alice { SEED_M } else { SEED_N }));
        let my_msg = (p + password_scalar * mine).compress().to_bytes();
        Ok(Self {
            role,
            my_name: my_name.to_vec(),
            their_name: their_name.to_vec(),
            private,
            password_hash,
            password: password_scalar,
            my_msg,
        })
    }

    pub fn msg(&self) -> &[u8; 32] {
        &self.my_msg
    }

    /// The shared 64-byte key.
    pub fn process(&self, their_msg: &[u8]) -> Result<[u8; 64]> {
        let their: [u8; 32] = their_msg.try_into().map_err(|_| eyre!("SPAKE2 message is {} bytes", their_msg.len()))?;
        let Some(q_star) = CompressedEdwardsY(their).decompress() else {
            bail!("SPAKE2 message isn't a point");
        };
        let theirs = prime_part(generate_point(if self.role == Role::Alice { SEED_N } else { SEED_M }));
        let q = q_star - self.password * theirs;
        // 8 × private applied to Q.
        let shared = (self.private * q.mul_by_cofactor()).compress().to_bytes();

        let mut sha = Sha512::new();
        if self.role == Role::Alice {
            update_with_length(&mut sha, &self.my_name);
            update_with_length(&mut sha, &self.their_name);
            update_with_length(&mut sha, &self.my_msg);
            update_with_length(&mut sha, &their);
        } else {
            update_with_length(&mut sha, &self.their_name);
            update_with_length(&mut sha, &self.my_name);
            update_with_length(&mut sha, &their);
            update_with_length(&mut sha, &self.my_msg);
        }
        update_with_length(&mut sha, &shared);
        update_with_length(&mut sha, &self.password_hash);
        Ok(sha.finish())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Against the y in BoringSSL's precomputed tables, which follows x.
    #[test]
    fn points_match_boringssl() {
        let n_y_head = [0x10, 0xe3, 0xdf, 0x0a, 0xe3, 0x7d, 0x8e, 0x7a];
        let m_y_head = [0x5a, 0xda, 0x7e, 0x4b, 0xf6, 0xdd, 0xd9, 0xad];
        assert_eq!(generate_point(SEED_N).compress().to_bytes()[..8], n_y_head);
        assert_eq!(generate_point(SEED_M).compress().to_bytes()[..8], m_y_head);
    }

    #[test]
    fn both_sides_agree() {
        let alice = Spake2::new(Role::Alice, b"a", b"b", b"password").unwrap();
        let bob = Spake2::new(Role::Bob, b"b", b"a", b"password").unwrap();
        assert_eq!(alice.process(bob.msg()).unwrap(), bob.process(alice.msg()).unwrap());
        let eve = Spake2::new(Role::Bob, b"b", b"a", b"wrong").unwrap();
        assert_ne!(alice.process(eve.msg()).unwrap(), eve.process(alice.msg()).unwrap());
    }
}
