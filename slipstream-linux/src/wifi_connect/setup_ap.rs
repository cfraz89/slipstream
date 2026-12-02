//! The setup AP: a `shared` NetworkManager profile on the uplink adapter. The portal URL option
//! (RFC 8910) comes from the packaged `dnsmasq-shared-slipstream.conf`.

use std::collections::HashMap;
use std::time::Duration;

use backon::{ConstantBuilder, Retryable};
use eyre::{Result, eyre};
use nm_automata::{
    ActiveConnectionState, ActiveProxy, ConnectionProfile, ConnectionSetting, Ipv4Method,
    Ipv4Setting, Ipv6Method, Ipv6Setting, SettingsConnectionProxy, WirelessMode,
    WirelessSecurityKeyMgmt, WirelessSecuritySetting, WirelessSetting, zbus::zvariant::OwnedValue,
};

use slipstream::config::{Wifi, WifiRole};

use super::networkmanager::{connection_by_uuid, get_network_manager, role_device};

/// Fixed because the packaged option 114 URL names it.
pub const AP_ADDRESS: &str = "10.42.0.1";
const AP_PREFIX: u32 = 24;

/// Fixed, so a leftover profile is reused.
const AP_UUID: &str = "0a3d5e5c-6b4e-5c2f-9d31-7e2a4c9f1b80";

/// Nothing orders this user unit after NetworkManager.
const UPLINK_RETRY_DELAY: Duration = Duration::from_secs(1);
const UPLINK_ATTEMPTS: usize = 20;

pub struct SetupAp {
    conn: SettingsConnectionProxy<'static>,
    ssid: String,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum UplinkState {
    Idle,
    /// On a network, which the AP would take down.
    Busy,
    Absent,
}

impl SetupAp {
    /// Associating counts as busy. Only Busy is final; the rest are retried.
    pub async fn uplink_state(wifi: &Wifi) -> UplinkState {
        use nm_automata::DeviceState as S;
        let settled = (|| async {
            match role_device(WifiRole::Uplink, wifi.selector(WifiRole::Uplink)).await {
                Ok(device) => match device.state().await {
                    Ok(
                        S::Activated
                        | S::Prepare
                        | S::Config
                        | S::NeedAuth
                        | S::IpConfig
                        | S::IpCheck
                        | S::Secondaries,
                    ) => Ok(UplinkState::Busy),
                    Ok(state) => {
                        tracing::debug!(?state, "Uplink not on a network yet");
                        Err(UplinkState::Idle)
                    }
                    Err(e) => {
                        tracing::debug!(%e, "Uplink state unreadable");
                        Err(UplinkState::Idle)
                    }
                },
                Err(err) => {
                    tracing::debug!(%err, "No uplink adapter yet");
                    Err(UplinkState::Absent)
                }
            }
        })
        .retry(
            ConstantBuilder::new()
                .with_delay(UPLINK_RETRY_DELAY)
                .with_max_times(UPLINK_ATTEMPTS),
        )
        .await
        .unwrap_or_else(|last| last);
        if settled != UplinkState::Busy {
            tracing::info!(?settled, "Uplink adapter never reached a network");
        }
        settled
    }

    pub async fn raise(wifi: &Wifi, ssid: &str, passphrase: &str) -> Result<Self> {
        if passphrase.len() < 8 {
            return Err(eyre!("WPA2 needs a passphrase of at least 8 characters"));
        }
        let nm = get_network_manager().await;
        let device = role_device(WifiRole::Uplink, wifi.selector(WifiRole::Uplink)).await?;
        let iface = device.interface().await?;

        let profile = ap_profile(ssid, passphrase, &iface);
        // The profile persists across reboots; add_and_activate would hit UuidExists.
        let (conn, active) = match connection_by_uuid(nm, AP_UUID).await {
            Some(existing) => {
                existing.update(&profile).await?;
                let active = nm.activate_connection(&existing, &device, None).await?;
                (existing, active)
            }
            None => {
                nm.add_and_activate_connection(&profile, &device, None)
                    .await?
            }
        };
        wait_for_ap(&active).await?;

        tracing::info!(%ssid, %iface, address = AP_ADDRESS, "Setup access point is up");
        Ok(SetupAp {
            conn,
            ssid: ssid.to_owned(),
        })
    }

    /// Also deletes the profile.
    pub async fn lower(self) {
        if let Err(e) = self.conn.delete().await {
            tracing::warn!(?e, ssid = %self.ssid, "Could not delete the setup AP profile");
        } else {
            tracing::info!(ssid = %self.ssid, "Setup access point is down");
        }
    }
}

fn ap_profile(ssid: &str, passphrase: &str, iface: &str) -> ConnectionProfile {
    let mut address = HashMap::new();
    address.insert(
        "address".to_owned(),
        OwnedValue::from(nm_automata::zbus::zvariant::Str::from(AP_ADDRESS)),
    );
    address.insert("prefix".to_owned(), OwnedValue::from(AP_PREFIX));

    ConnectionProfile::new(ssid)
        .connection(
            ConnectionSetting::default()
                .id(ssid)
                .uuid(AP_UUID)
                .interface_name(iface)
                .autoconnect(false),
        )
        .wireless(
            WirelessSetting::default()
                .ssid(ssid)
                .mode(WirelessMode::Ap)
                .hidden(false),
        )
        .wireless_security(
            WirelessSecuritySetting::default()
                .key_mgmt(WirelessSecurityKeyMgmt::WpaPsk)
                .psk(passphrase),
        )
        .ipv4(
            Ipv4Setting::default()
                .method(Ipv4Method::Shared)
                .address_data(vec![address])
                .never_default(true),
        )
        .ipv6(Ipv6Setting::default().method(Ipv6Method::LinkLocal))
}

async fn wait_for_ap(active: &ActiveProxy<'_>) -> Result<()> {
    use futures::StreamExt;
    let mut states = active.receive_state_changed().await;
    loop {
        match active.state().await? {
            ActiveConnectionState::Activated => return Ok(()),
            ActiveConnectionState::Deactivating | ActiveConnectionState::Deactivated => {
                return Err(eyre!(
                    "The setup access point went down while coming up - does this adapter support \
                     AP mode? (`iw list` must show AP under supported interface modes)"
                ));
            }
            _ => {}
        }
        if states.next().await.is_none() {
            return Err(eyre!("NetworkManager stopped reporting on the setup AP"));
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ap_profile_is_an_ap_that_shares_a_fixed_address() {
        let profile = ap_profile("slipstream-setup", "hunter2hunter2", "wlan1");
        let wireless = profile.wireless.expect("no wireless setting");
        assert_eq!(wireless.mode, Some(WirelessMode::Ap));
        assert_eq!(
            wireless.ssid,
            Some(nm_automata::Ssid::from("slipstream-setup"))
        );

        let ipv4 = profile.ipv4.expect("no ipv4 setting");
        assert_eq!(ipv4.method, Some(Ipv4Method::Shared));
        let address = ipv4.address_data.expect("no address");
        assert_eq!(address.len(), 1);
        assert_eq!(
            address[0]
                .get("address")
                .and_then(|v| String::try_from(v.clone()).ok()),
            Some(AP_ADDRESS.to_owned())
        );
        assert_eq!(
            address[0]
                .get("prefix")
                .and_then(|v| u32::try_from(v.clone()).ok()),
            Some(AP_PREFIX)
        );

        // Never the CarPlay radio.
        assert_eq!(
            profile
                .connection
                .expect("no connection setting")
                .interface_name
                .as_deref(),
            Some("wlan1")
        );
    }

    #[tokio::test]
    async fn a_short_passphrase_is_refused_before_touching_networkmanager() {
        let err = match SetupAp::raise(&Wifi::default(), "slipstream-setup", "short").await {
            Err(e) => e,
            Ok(_) => panic!("a 5-character passphrase is not a valid WPA2 key"),
        };
        assert!(err.to_string().contains("at least 8"));
    }
}
