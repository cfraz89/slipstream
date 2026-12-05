//! `adb pair <host> <port> <code>` or `adb shell <host> <port> <command>`, with the key in ./adbkey.pem.

use eyre::{Result, eyre};
use std::path::Path;

fn main() -> Result<()> {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let key = slipstream_adb::Key::load_or_create(Path::new("adbkey.pem"))?;
    match args.as_slice() {
        [verb, host, port, rest] if verb == "pair" => {
            slipstream_adb::pair(&key, host, port.parse()?, rest, "slipstream-test")?;
            println!("paired");
        }
        [verb, host, port, rest] if verb == "shell" => {
            print!("{}", slipstream_adb::shell(&key, host, port.parse()?, rest)?);
        }
        _ => return Err(eyre!("usage: adb pair|shell <host> <port> <code|command>")),
    }
    Ok(())
}
