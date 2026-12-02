//! Touch over libei from `ConnectToEIS`. The portal's `NotifyTouch*` methods can't address a
//! scaled monitor correctly; EI regions are in logical pixels.
//!
//! `reis` is `!Send`, so it runs on its own thread; dropping [`EiTouch`] ends it.
use std::time::Instant;

use ashpd::desktop::{
    Session,
    remote_desktop::{ConnectToEISOptions, RemoteDesktop},
};
use eyre::{Result, eyre};
use futures::StreamExt;
use libslipstream::carplay_init::{TouchEvent, TouchEventType};
use reis::event::{DeviceCapability, EiEvent};
use reis::{ei, event};
use tokio::sync::{mpsc, oneshot};
use tracing::debug;

/// For a touchscreen to be offered and resumed.
const READY_TIMEOUT: std::time::Duration = std::time::Duration::from_secs(3);

/// Only fills if the EI thread stalls.
const COMMAND_QUEUE: usize = 256;

pub struct EiTouch {
    commands: mpsc::Sender<Command>,
}

enum Command {
    /// Accessory coordinates; the EI thread owns the regions to map them into.
    Touch {
        event: TouchEvent,
        accessory_size: (u32, u32),
    },
    ReleaseAll,
}

impl EiTouch {
    /// Waits for a touchscreen to be resumed. On failure, fall back to `NotifyTouch*`.
    pub async fn connect(
        remote_desktop: &RemoteDesktop,
        session: &Session<RemoteDesktop>,
        mapping_id: Option<String>,
    ) -> Result<Self> {
        let fd = remote_desktop
            .connect_to_eis(session, ConnectToEISOptions::default())
            .await
            .map_err(|e| eyre!("ConnectToEIS failed (portal too old for libei?): {e}"))?;
        Self::from_stream(std::os::unix::net::UnixStream::from(fd), mapping_id).await
    }

    pub async fn from_stream(
        stream: std::os::unix::net::UnixStream,
        mapping_id: Option<String>,
    ) -> Result<Self> {
        let (commands, command_rx) = mpsc::channel(COMMAND_QUEUE);
        let (ready_tx, ready_rx) = oneshot::channel();
        std::thread::Builder::new()
            .name("slipstream-libei".into())
            .spawn(move || ei_thread(stream, mapping_id, command_rx, ready_tx))
            .map_err(|e| eyre!("spawn libei thread: {e}"))?;

        match ready_rx.await {
            Ok(Ok(())) => Ok(Self { commands }),
            Ok(Err(e)) => Err(e),
            Err(_) => Err(eyre!("libei thread exited during setup")),
        }
    }

    /// Non-blocking. An error means the connection is gone.
    pub fn send_touch(&self, event: &TouchEvent, accessory_size: (u32, u32)) -> Result<()> {
        self.send(Command::Touch {
            event: event.clone(),
            accessory_size,
        })
    }

    /// The connection outlives accessory sessions.
    pub fn release_all(&self) -> Result<()> {
        self.send(Command::ReleaseAll)
    }

    fn send(&self, command: Command) -> Result<()> {
        match self.commands.try_send(command) {
            Ok(()) => Ok(()),
            Err(mpsc::error::TrySendError::Full(_)) => {
                tracing::warn!("libei command queue full, dropping event");
                Ok(())
            }
            Err(mpsc::error::TrySendError::Closed(_)) => Err(eyre!("libei connection closed")),
        }
    }

    #[cfg(test)]
    pub fn is_connected(&self) -> bool {
        !self.commands.is_closed()
    }
}

fn ei_thread(
    stream: std::os::unix::net::UnixStream,
    mapping_id: Option<String>,
    commands: mpsc::Receiver<Command>,
    ready: oneshot::Sender<Result<()>>,
) {
    let runtime = match tokio::runtime::Builder::new_current_thread()
        .enable_all()
        .build()
    {
        Ok(runtime) => runtime,
        Err(e) => {
            let _ = ready.send(Err(eyre!("libei runtime: {e}")));
            return;
        }
    };
    let local = tokio::task::LocalSet::new();
    local.block_on(&runtime, async move {
        if let Err(e) = ei_loop(stream, mapping_id, commands, ready).await {
            tracing::warn!("libei thread ended: {e}");
        }
    });
}

async fn ei_loop(
    stream: std::os::unix::net::UnixStream,
    mapping_id: Option<String>,
    mut commands: mpsc::Receiver<Command>,
    ready: oneshot::Sender<Result<()>>,
) -> Result<()> {
    let context = ei::Context::new(stream).map_err(|e| eyre!("EI context: {e}"))?;
    let (connection, mut events) = match context
        .handshake_tokio("slipstream", ei::handshake::ContextType::Sender)
        .await
    {
        Ok(pair) => pair,
        Err(e) => {
            let _ = ready.send(Err(eyre!("EI handshake: {e}")));
            return Ok(());
        }
    };

    let mut session = EiSession {
        connection,
        mapping_id,
        started: Instant::now(),
        touch: None,
        sequence: 0,
        ready: Some(ready),
        slots: SlotTracker::default(),
    };
    let deadline = tokio::time::sleep(READY_TIMEOUT);
    tokio::pin!(deadline);

    loop {
        tokio::select! {
            () = &mut deadline, if session.ready.is_some() => {
                session.fail_ready(eyre!(
                    "no libei touchscreen became available within {READY_TIMEOUT:?} (does the \
                     portal session include the touchscreen device type?)"
                ));
                return Ok(());
            }
            event = events.next() => {
                match event {
                    Some(Ok(event)) => session.handle_event(event),
                    Some(Err(e)) => return Err(eyre!("EI event stream: {e}")),
                    None => {
                        session.fail_ready(eyre!("EI server closed the connection"));
                        return Ok(());
                    }
                }
                let _ = session.connection.flush();
            }
            command = commands.recv() => {
                let Some(command) = command else {
                    debug!("libei command channel closed, shutting the EI thread down");
                    return Ok(());
                };
                match &command {
                    Command::Touch { event, accessory_size } => session.inject(event, *accessory_size),
                    Command::ReleaseAll => session.release_all(),
                }
            }
        }
    }
}

struct EiSession {
    connection: event::Connection,
    /// Picks the streamed monitor's region.
    mapping_id: Option<String>,
    /// Timestamps are microseconds on any monotonic clock.
    started: Instant,
    touch: Option<TouchDevice>,
    /// For `start_emulating`; increases per run.
    sequence: u32,
    ready: Option<oneshot::Sender<Result<()>>>,
    slots: SlotTracker,
}

struct TouchDevice {
    device: event::Device,
    touchscreen: ei::Touchscreen,
    /// Between `resumed` and `paused`.
    emulating: bool,
}

impl EiSession {
    fn handle_event(&mut self, event: EiEvent) {
        match event {
            EiEvent::SeatAdded(seat) => {
                seat.seat.bind_capabilities(DeviceCapability::Touch.into());
                debug!("EI seat {:?}: bound touch capability", seat.seat.name());
            }
            EiEvent::DeviceAdded(added) => {
                let device = added.device;
                if !device.has_capability(DeviceCapability::Touch) {
                    debug!("EI device {:?} can't do touch, ignoring", device.name());
                    return;
                }
                let Some(touchscreen) = device.interface::<ei::Touchscreen>() else {
                    tracing::warn!("EI device claims touch but exposes no ei_touchscreen");
                    return;
                };
                debug!(
                    "EI touchscreen added: {:?}, regions {:?}",
                    device.name(),
                    describe_regions(device.regions())
                );
                self.touch = Some(TouchDevice {
                    device,
                    touchscreen,
                    emulating: false,
                });
            }
            EiEvent::DeviceResumed(resumed) => {
                let serial = self.connection.serial();
                let sequence = self.sequence;
                let Some(touch) = self.touch.as_mut().filter(|t| t.device == resumed.device) else {
                    return;
                };
                touch.device.device().start_emulating(serial, sequence);
                touch.emulating = true;
                self.slots.clear();
                self.sequence = sequence.wrapping_add(1);
                let regions = describe_regions(touch.device.regions());
                debug!("EI touchscreen resumed (sequence {sequence})");
                if let Some(ready) = self.ready.take() {
                    tracing::info!(
                        "libei touch ready: regions {regions:?}, stream mapping_id {:?}",
                        self.mapping_id
                    );
                    let _ = ready.send(Ok(()));
                }
            }
            EiEvent::DevicePaused(paused) => {
                if let Some(touch) = self.touch.as_mut().filter(|t| t.device == paused.device) {
                    touch.emulating = false;
                    // Mutter releases them on pause.
                    self.slots.clear();
                    debug!("EI touchscreen paused");
                }
            }
            EiEvent::DeviceRemoved(removed)
                if self
                    .touch
                    .as_ref()
                    .is_some_and(|t| t.device == removed.device) =>
            {
                self.touch = None;
                self.slots.clear();
                debug!("EI touchscreen removed");
            }
            EiEvent::Disconnected(disconnected) => {
                tracing::warn!(
                    "EI server disconnected: {}",
                    disconnected
                        .explanation
                        .as_deref()
                        .unwrap_or("no reason given")
                );
                self.touch = None;
                self.slots.clear();
                self.fail_ready(eyre!("EI server disconnected"));
            }
            _ => {}
        }
    }

    fn inject(&mut self, event: &TouchEvent, accessory_size: (u32, u32)) {
        let Some(touch) = self.touch.as_ref().filter(|t| t.emulating) else {
            debug!("libei touch dropped: no device emulating");
            return;
        };
        if !self.slots.allows(event.event_type, event.slot) {
            debug!(
                "libei touch {:?} slot={} dropped: not valid for the slot's current state",
                event.event_type, event.slot
            );
            return;
        }
        let Some(region) = pick_region(touch.device.regions(), self.mapping_id.as_deref()) else {
            debug!("libei touch dropped: touchscreen has no region");
            return;
        };
        let (x, y) = region_position(region, event.x, event.y, accessory_size);
        debug!(
            "libei touch {:?} slot={} accessory=({:.0},{:.0}) accessory_size={accessory_size:?} \
             region={}x{}+{}+{} -> ({x:.1},{y:.1})",
            event.event_type,
            event.slot,
            event.x,
            event.y,
            region.width,
            region.height,
            region.x,
            region.y
        );

        match event.event_type {
            TouchEventType::Down => touch.touchscreen.down(event.slot, x, y),
            TouchEventType::Motion => touch.touchscreen.motion(event.slot, x, y),
            TouchEventType::Up => touch.touchscreen.up(event.slot),
        }
        self.slots.record(event.event_type, event.slot);
        self.frame();
    }

    fn release_all(&mut self) {
        let Some(touch) = self.touch.as_ref().filter(|t| t.emulating) else {
            self.slots.clear();
            return;
        };
        for slot in self.slots.take_down() {
            debug!("libei releasing held slot {slot} at end of session");
            touch.touchscreen.up(slot);
            self.frame();
        }
    }

    /// One per event: `down` may not share a frame with `motion` or `up`.
    fn frame(&self) {
        let Some(touch) = self.touch.as_ref() else {
            return;
        };
        touch.device.device().frame(
            self.connection.serial(),
            self.started.elapsed().as_micros() as u64,
        );
        if let Err(e) = self.connection.flush() {
            tracing::warn!("EI flush failed: {e}");
        }
    }

    fn fail_ready(&mut self, error: eyre::Report) {
        if let Some(ready) = self.ready.take() {
            let _ = ready.send(Err(error));
        }
    }
}

/// Mutter's EIS aborts gnome-shell on an `up` for a slot it never acquired, and a stray `motion`
/// moves the wrong finger.
#[derive(Default)]
struct SlotTracker {
    down: std::collections::BTreeSet<u32>,
}

impl SlotTracker {
    fn allows(&self, event_type: TouchEventType, slot: u32) -> bool {
        let is_down = self.down.contains(&slot);
        match event_type {
            // A second down leaks slots in Mutter.
            TouchEventType::Down => !is_down,
            TouchEventType::Motion | TouchEventType::Up => is_down,
        }
    }

    fn record(&mut self, event_type: TouchEventType, slot: u32) {
        match event_type {
            TouchEventType::Down => {
                self.down.insert(slot);
            }
            TouchEventType::Up => {
                self.down.remove(&slot);
            }
            TouchEventType::Motion => {}
        }
    }

    /// For when the compositor has already dropped them.
    fn clear(&mut self) {
        self.down.clear();
    }

    fn take_down(&mut self) -> Vec<u32> {
        std::mem::take(&mut self.down).into_iter().collect()
    }
}

fn pick_region<'a>(
    regions: &'a [event::Region],
    mapping_id: Option<&str>,
) -> Option<&'a event::Region> {
    if let Some(id) = mapping_id
        && let Some(region) = regions.iter().find(|r| r.mapping_id.as_deref() == Some(id))
    {
        return Some(region);
    }
    regions.first()
}

/// Clamped inside: EIS silently drops out-of-region touch, and accessories report the edge.
fn region_position(
    region: &event::Region,
    x: f64,
    y: f64,
    accessory_size: (u32, u32),
) -> (f32, f32) {
    let (accessory_w, accessory_h) = (f64::from(accessory_size.0), f64::from(accessory_size.1));
    let (rw, rh) = (f64::from(region.width), f64::from(region.height));
    let (sx, sy) = if accessory_w > 0.0 && accessory_h > 0.0 {
        (x * rw / accessory_w, y * rh / accessory_h)
    } else {
        (x, y)
    };
    let clamp = |v: f64, extent: f64| v.clamp(0.0, (extent - 1.0).max(0.0));
    (
        (f64::from(region.x) + clamp(sx, rw)) as f32,
        (f64::from(region.y) + clamp(sy, rh)) as f32,
    )
}

/// `event::Region` isn't `Debug`.
fn describe_regions(regions: &[event::Region]) -> Vec<String> {
    regions
        .iter()
        .map(|r| {
            format!(
                "{}x{}+{}+{}@{}{}",
                r.width,
                r.height,
                r.x,
                r.y,
                r.scale,
                r.mapping_id
                    .as_deref()
                    .map(|m| format!(" id={m}"))
                    .unwrap_or_default()
            )
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn region(x: u32, y: u32, width: u32, height: u32, mapping_id: Option<&str>) -> event::Region {
        event::Region {
            x,
            y,
            width,
            height,
            scale: 1.0,
            mapping_id: mapping_id.map(str::to_string),
        }
    }

    #[test]
    fn accessory_touch_maps_into_the_region() {
        let r = region(0, 0, 1728, 1080, None);
        assert_eq!(region_position(&r, 0.0, 0.0, (1080, 600)), (0.0, 0.0));
        assert_eq!(
            region_position(&r, 540.0, 300.0, (1080, 600)),
            (864.0, 540.0)
        );
        assert_eq!(
            region_position(&r, 1080.0, 600.0, (1080, 600)),
            (1727.0, 1079.0)
        );
        assert_eq!(
            region_position(&r, -5.0, 9000.0, (1080, 600)),
            (0.0, 1079.0)
        );
    }

    #[test]
    fn region_offset_is_applied() {
        let r = region(1728, 0, 1920, 1080, None);
        assert_eq!(
            region_position(&r, 540.0, 300.0, (1080, 600)),
            (1728.0 + 960.0, 540.0)
        );
    }

    #[test]
    fn slot_tracker_only_allows_well_formed_sequences() {
        use TouchEventType::{Down, Motion, Up};
        let mut slots = SlotTracker::default();

        assert!(!slots.allows(Up, 0));
        assert!(!slots.allows(Motion, 0));
        assert!(slots.allows(Down, 0));

        slots.record(Down, 0);
        assert!(slots.allows(Motion, 0));
        assert!(slots.allows(Up, 0));
        assert!(!slots.allows(Down, 0));
        assert!(slots.allows(Down, 1));
        assert!(!slots.allows(Up, 1));

        slots.record(Up, 0);
        assert!(
            !slots.allows(Up, 0),
            "a duplicate up is exactly what crashed gnome-shell"
        );
        assert!(!slots.allows(Motion, 0));
        assert!(
            slots.allows(Down, 0),
            "the slot can be re-used after the up"
        );
    }

    #[test]
    fn clearing_forgets_held_slots() {
        use TouchEventType::{Down, Up};
        let mut slots = SlotTracker::default();
        slots.record(Down, 0);
        slots.record(Down, 1);
        slots.clear();
        assert!(!slots.allows(Up, 0));
        assert!(!slots.allows(Up, 1));

        slots.record(Down, 2);
        slots.record(Down, 5);
        assert_eq!(slots.take_down(), vec![2, 5]);
        assert!(slots.take_down().is_empty());
        assert!(!slots.allows(Up, 2));
    }

    #[test]
    fn region_is_picked_by_stream_mapping_id() {
        let regions = [
            region(0, 0, 1728, 1080, Some("monitor-a")),
            region(1728, 0, 1920, 1080, Some("monitor-b")),
        ];
        assert_eq!(
            pick_region(&regions, Some("monitor-b")).unwrap().x,
            1728,
            "the region matching the streamed monitor must win"
        );
        assert_eq!(pick_region(&regions, None).unwrap().x, 0);
        assert_eq!(pick_region(&regions, Some("nope")).unwrap().x, 0);
        assert!(pick_region(&[], Some("monitor-a")).is_none());
    }
}
