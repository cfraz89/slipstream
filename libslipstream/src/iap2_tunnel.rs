//! iAP2 carried in `iAPSendMessage` commands on the AirPlay control channel, where the session
//! moves once AirPlay is up and the accessory drops RFCOMM.
//!
//! A plain byte stream: messages don't align with iAP2 frames, so `Iap2` re-frames it as it does
//! over RFCOMM.

use catplay_carplay::carplay_tx::{AirPlayTransmitter, AirPlayTransmitterProxyRef};
use catplay_carplay::msg::{Command, CommandIApSendMessage};
use deku::prelude::*;
use iap2_proto::iap2::Iap2;
use iap2_proto::ops::control::{ControlMessage, ControlMessageId};
use std::sync::Arc;
use std::time::Duration;
use tokio::io::{AsyncReadExt, AsyncWriteExt, DuplexStream};
use tokio::sync::{mpsc, Notify};

const SEND_TIMEOUT: Duration = Duration::from_secs(5);

/// Large enough never to backpressure the AirPlay event loop.
const PIPE_CAPACITY: usize = 64 * 1024;

pub type TunnelStream = DuplexStream;

/// Incoming `iAPSendMessage` payloads go to [`Tunnel::deliver`].
pub fn open(tx: AirPlayTransmitterProxyRef) -> (TunnelStream, Tunnel) {
    let (ours, theirs) = tokio::io::duplex(PIPE_CAPACITY);
    let (inbound_tx, inbound_rx) = mpsc::channel::<Vec<u8>>(64);
    let used = Arc::new(Notify::new());
    tokio::spawn(pump(theirs, inbound_rx, tx));
    (
        ours,
        Tunnel {
            inbound: inbound_tx,
            used,
        },
    )
}

#[derive(Clone)]
pub struct Tunnel {
    inbound: mpsc::Sender<Vec<u8>>,
    used: Arc<Notify>,
}

impl Tunnel {
    /// Fires on the accessory's first message. Accessories don't advertise the tunnel, so a link
    /// started before then waits for a SYN that never comes.
    pub fn when_used(&self) -> Arc<Notify> {
        self.used.clone()
    }

    /// Drops when full rather than block the AirPlay command handler; the link layer retransmits.
    pub fn deliver(&self, data: Vec<u8>) {
        self.used.notify_one();
        if self.inbound.try_send(data).is_err() {
            tracing::warn!("iAP2 tunnel inbound full; dropping a frame");
        }
    }
}

async fn pump(
    mut pipe: DuplexStream,
    mut inbound: mpsc::Receiver<Vec<u8>>,
    tx: AirPlayTransmitterProxyRef,
) {
    let mut out = vec![0u8; 4096];
    loop {
        tokio::select! {
            read = pipe.read(&mut out) => match read {
                Ok(0) | Err(_) => break,
                Ok(n) => {
                    let cmd = Command::IApSendMessage(CommandIApSendMessage {
                        data: out[..n].to_vec().into(),
                    });
                    match tx.send_command_noresp(&cmd, SEND_TIMEOUT) {
                        Ok(_) => tracing::trace!(bytes = n, "iAP2 tunnel -> accessory"),
                        Err(e) => {
                            tracing::warn!(?e, "iAP2 tunnel send failed; closing");
                            break;
                        }
                    }
                }
            },
            frame = inbound.recv() => match frame {
                None => break,
                Some(data) => {
                    tracing::trace!(bytes = data.len(), "iAP2 tunnel <- accessory");
                    if pipe.write_all(&data).await.is_err() {
                        break;
                    }
                }
            },
        }
    }
    tracing::debug!("iAP2 tunnel closed");
}

pub async fn start_session(
    stream: TunnelStream,
    used: Arc<Notify>,
) -> eyre::Result<Iap2<TunnelStream>> {
    used.notified().await;
    tracing::info!("Accessory used the iAP tunnel; bringing iAP2 up over it");
    let iap2 = Iap2::start(stream).await?;
    tracing::info!("iAP2 tunnel link established");
    Ok(iap2)
}

/// Drives the link layer for the AirPlay session's life. Control messages are only logged.
pub async fn run<S>(iap2: Iap2<S>)
where
    S: tokio::io::AsyncRead + tokio::io::AsyncWrite + Unpin + Send,
{
    loop {
        tokio::select! {
            received = iap2.receive_packet() => match received {
                Ok(packet) => {
                    if packet.header.control.syn {
                        tracing::warn!("Accessory re-sent SYN on the tunnel; ending");
                        return;
                    }
                    match ControlMessage::from_bytes((&packet.payload, 0)) {
                        Ok((_, msg)) => tracing::info!(
                            id = ?msg.message_id,
                            params = msg.parameters.len(),
                            payload = %loggable(msg.message_id, &packet.payload),
                            "iAP2 tunnel: control message"
                        ),
                        Err(_) => tracing::info!(
                            bytes = packet.payload.len(),
                            payload = %hex(&packet.payload),
                            "iAP2 tunnel: non-control session data"
                        ),
                    }
                }
                Err(e) => {
                    tracing::warn!(?e, "iAP2 tunnel link ended");
                    return;
                }
            },
            // Transmitting must stay outside the select; it isn't cancellation-safe.
            () = iap2.wait_for_link_work() => {}
        }
        if let Err(e) = iap2.maintain().await {
            tracing::warn!(?e, "iAP2 tunnel maintenance failed");
            return;
        }
    }
}

/// Withholds messages carrying the WiFi password.
fn loggable(id: ControlMessageId, payload: &[u8]) -> String {
    match id {
        ControlMessageId::AccessoryWiFiConfigurationInformation
        | ControlMessageId::CarPlayStartSession => String::from("(withheld)"),
        _ => hex(payload),
    }
}

fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}
