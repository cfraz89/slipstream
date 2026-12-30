//! The phone's sound on the accessory's speakers. The stream and the speakers are held only while
//! something plays, and the accessory can take them back.

use std::sync::Arc;
use std::time::Duration;

use catplay_carplay::carplay_tx::{AirPlayTransmitter, AirPlayTransmitterProxyRef, TeardownGuard};
use catplay_carplay::modes::ResourceState;
use catplay_carplay::msg::StreamType;
use tokio::sync::{mpsc, oneshot, watch};
use tokio::time::Instant;

use crate::airplay::{MediaAudioConfig, MediaPcmRecorder};

/// What an iPhone asks for on its media stream, far above the output latency in `/info`.
const LATENCY: Duration = Duration::from_millis(1000);

/// catplay plays out [`LATENCY`] before TEARDOWN, and a SETUP meanwhile would stall the session.
const TEARDOWN: Duration = Duration::from_millis(1200);

/// Covers the gap between tracks.
const LINGER: Duration = Duration::from_secs(5);

/// The phone's side. None of these may block.
pub trait MediaPlayer: Send + Sync + 'static {
    /// Keep the phone's sound off its speaker. Idempotent.
    fn hold(&self, config: &MediaAudioConfig);
    /// The phone plays its sound itself.
    fn release(&self);
    /// The held sound, until [`Self::stop`].
    fn start(&self) -> mpsc::Receiver<Vec<i16>>;
    fn stop(&self);
    /// Ask whatever is playing to pause.
    fn pause(&self);
    fn resume(&self);
}

/// Where the user wants the phone's sound.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub enum Output {
    #[default]
    Accessory,
    Phone,
}

pub struct MediaSource {
    pub player: Arc<dyn MediaPlayer>,
    /// Whether the phone is playing anything worth the accessory's speakers.
    pub playing: watch::Receiver<bool>,
    pub output: watch::Receiver<Output>,
}

/// What the accessory did with main audio.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Interruption {
    Taken,
    Borrowed,
    Returned,
}

impl Interruption {
    pub(crate) fn between(before: ResourceState, after: ResourceState) -> Option<Self> {
        match (before, after) {
            _ if before == after => None,
            (_, ResourceState::AccessoryHas) => Some(Self::Taken),
            (_, ResourceState::AccessoryBorrowed) => Some(Self::Borrowed),
            (ResourceState::AccessoryBorrowed, _) => Some(Self::Returned),
            _ => None,
        }
    }
}

/// Asked of whoever owns the session's modes.
pub(crate) enum MainAudio {
    /// Answers whether the accessory allows it.
    Take(oneshot::Sender<bool>),
    /// Back to whoever had it.
    Release,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Phase {
    /// Until playback next starts, so also after the accessory takes over.
    Closed,
    Open,
    /// Open with nothing playing.
    Lingering,
    /// The accessory has the speakers for now.
    Borrowed { resume: bool },
    /// The user has the sound on the phone.
    OnPhone,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Event {
    Playing,
    Stopped,
    LingerOver,
    Accessory(Interruption),
    Output(Output),
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Action {
    Open,
    Close,
    Pause,
    Resume,
    Hold,
    LetGo,
}

fn step(phase: Phase, event: Event) -> (Phase, &'static [Action]) {
    use Action::{Close, Hold, LetGo, Open, Pause, Resume};
    use Interruption::{Borrowed, Returned, Taken};
    match (phase, event) {
        (Phase::OnPhone, Event::Output(Output::Accessory)) => (Phase::Closed, &[Hold]),
        // The return is to us, with nothing to play.
        (Phase::OnPhone, Event::Accessory(Returned)) => (Phase::OnPhone, &[Close]),
        (Phase::OnPhone, _) => (Phase::OnPhone, &[]),
        // The accessory plays out what it has first, so the two are never heard at once.
        (Phase::Open | Phase::Lingering, Event::Output(Output::Phone)) => {
            (Phase::OnPhone, &[Close, LetGo])
        }
        (Phase::Borrowed { resume: true }, Event::Output(Output::Phone)) => {
            (Phase::OnPhone, &[LetGo, Resume])
        }
        (_, Event::Output(Output::Phone)) => (Phase::OnPhone, &[LetGo]),

        (Phase::Closed, Event::Playing) => (Phase::Open, &[Open]),
        (Phase::Lingering, Event::Playing) => (Phase::Open, &[]),
        (Phase::Borrowed { .. }, Event::Playing) => (Phase::Borrowed { resume: true }, &[]),

        (Phase::Open, Event::Stopped) => (Phase::Lingering, &[]),
        (Phase::Lingering, Event::LingerOver) => (Phase::Closed, &[Close]),

        (Phase::Open, Event::Accessory(Taken)) => (Phase::Closed, &[Pause, Close]),
        (Phase::Lingering, Event::Accessory(Taken)) => (Phase::Closed, &[Close]),
        (Phase::Borrowed { .. }, Event::Accessory(Taken)) => (Phase::Closed, &[]),

        (Phase::Open, Event::Accessory(Borrowed)) => {
            (Phase::Borrowed { resume: true }, &[Pause, Close])
        }
        (Phase::Lingering, Event::Accessory(Borrowed)) => {
            (Phase::Borrowed { resume: false }, &[Close])
        }
        (Phase::Closed, Event::Accessory(Borrowed)) => (Phase::Borrowed { resume: false }, &[]),

        // Lingering, as the phone may not start again.
        (Phase::Borrowed { resume: true }, Event::Accessory(Returned)) => {
            (Phase::Lingering, &[Open, Resume])
        }
        // The return is to us, with nothing to play.
        (Phase::Borrowed { resume: false }, Event::Accessory(Returned)) => (Phase::Closed, &[Close]),

        _ => (phase, &[]),
    }
}

pub(crate) async fn run(
    tx: AirPlayTransmitterProxyRef,
    config: MediaAudioConfig,
    source: MediaSource,
    main_audio: mpsc::Sender<MainAudio>,
    mut interruptions: mpsc::UnboundedReceiver<Interruption>,
) {
    let MediaSource { player, mut playing, mut output } = source;
    let mut phase = match *output.borrow_and_update() {
        Output::Accessory => {
            player.hold(&config);
            Phase::Closed
        }
        Output::Phone => Phase::OnPhone,
    };
    let mut stream: Option<TeardownGuard<StreamType>> = None;
    let mut linger_until = Instant::now();
    let mut started = *playing.borrow_and_update();
    loop {
        let event = if std::mem::take(&mut started) {
            Event::Playing
        } else {
            tokio::select! {
                interruption = interruptions.recv() => match interruption {
                    Some(interruption) => Event::Accessory(interruption),
                    None => return,
                },
                changed = playing.changed() => match changed {
                    Ok(()) if *playing.borrow_and_update() => Event::Playing,
                    Ok(()) => Event::Stopped,
                    Err(_) => return,
                },
                changed = output.changed() => match changed {
                    Ok(()) => {
                        let output = *output.borrow_and_update();
                        // What's playing already won't start again.
                        started = output == Output::Accessory && *playing.borrow_and_update();
                        Event::Output(output)
                    }
                    Err(_) => return,
                },
                () = tokio::time::sleep_until(linger_until), if phase == Phase::Lingering => {
                    // Playback the accessory interrupted may never have stopped.
                    if *playing.borrow() { Event::Playing } else { Event::LingerOver }
                }
            }
        };
        let (next, actions) = step(phase, event);
        if next != phase {
            tracing::info!(?event, from = ?phase, to = ?next, "Media audio");
        }
        phase = next;
        for action in actions {
            match action {
                Action::Pause => player.pause(),
                Action::Resume => player.resume(),
                Action::Hold => {
                    // Drops what was captured before the phone had it.
                    player.stop();
                    player.hold(&config);
                }
                Action::LetGo => player.release(),
                Action::Open => {
                    stream = open(&tx, &config, player.as_ref(), &main_audio).await;
                    if stream.is_none() {
                        phase = Phase::Closed;
                    }
                }
                Action::Close => {
                    player.stop();
                    if stream.take().is_some() {
                        tokio::time::sleep(TEARDOWN).await;
                    }
                    let _ = main_audio.send(MainAudio::Release).await;
                }
            }
        }
        if phase == Phase::Lingering {
            linger_until = Instant::now() + LINGER;
        }
    }
}

async fn open(
    tx: &AirPlayTransmitterProxyRef,
    config: &MediaAudioConfig,
    player: &dyn MediaPlayer,
    main_audio: &mpsc::Sender<MainAudio>,
) -> Option<TeardownGuard<StreamType>> {
    let (reply, taken) = oneshot::channel();
    main_audio.send(MainAudio::Take(reply)).await.ok()?;
    if !taken.await.unwrap_or(false) {
        tracing::warn!("The accessory won't give up main audio; the phone plays its own sound");
        player.release();
        return None;
    }
    // A refusal releases it.
    player.hold(config);
    // Ahead of SETUP, so less of the start is lost.
    let samples = player.start();
    match tx
        .setup_audio(
            LATENCY,
            config.stream_type,
            config.audio_format,
            config.audio_type,
            None,
            Box::new(MediaPcmRecorder::new(samples)),
        )
        .await
    {
        Ok(stream) => {
            tracing::info!(format = ?config.audio_format, "Media audio stream open");
            Some(stream)
        }
        Err(e) => {
            tracing::warn!("Media audio setup failed; the phone plays its own sound: {e}");
            player.stop();
            player.release();
            let _ = main_audio.send(MainAudio::Release).await;
            None
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// The phase and every action after `events`.
    fn after(events: &[Event]) -> (Phase, Vec<Action>) {
        events.iter().fold((Phase::Closed, Vec::new()), |(phase, mut done), event| {
            let (phase, actions) = step(phase, *event);
            done.extend(actions);
            (phase, done)
        })
    }

    const TAKEN: Event = Event::Accessory(Interruption::Taken);
    const BORROWED: Event = Event::Accessory(Interruption::Borrowed);
    const RETURNED: Event = Event::Accessory(Interruption::Returned);

    #[test]
    fn open_only_while_playing() {
        use Action::{Close, Open};
        assert_eq!(after(&[]), (Phase::Closed, vec![]));
        assert_eq!(after(&[Event::Playing]), (Phase::Open, vec![Open]));
        assert_eq!(
            after(&[Event::Playing, Event::Stopped, Event::LingerOver]),
            (Phase::Closed, vec![Open, Close])
        );
    }

    #[test]
    fn stays_open_between_tracks() {
        assert_eq!(
            after(&[Event::Playing, Event::Stopped, Event::Playing]),
            (Phase::Open, vec![Action::Open])
        );
    }

    #[test]
    fn taking_the_speakers_pauses_the_phone_until_it_plays_again() {
        use Action::{Close, Open, Pause};
        let taken = [Event::Playing, TAKEN, Event::Stopped];
        assert_eq!(after(&taken), (Phase::Closed, vec![Open, Pause, Close]));
        assert_eq!(
            after(&[&taken[..], &[Event::Playing]].concat()),
            (Phase::Open, vec![Open, Pause, Close, Open])
        );
    }

    #[test]
    fn borrowing_the_speakers_resumes_the_phone_after() {
        use Action::{Close, Open, Pause, Resume};
        let returned = [Event::Playing, BORROWED, Event::Stopped, RETURNED];
        assert_eq!(after(&returned), (Phase::Lingering, vec![Open, Pause, Close, Open, Resume]));
        assert_eq!(after(&[&returned[..], &[Event::Playing]].concat()).0, Phase::Open);
    }

    #[test]
    fn a_borrow_leaves_a_silent_phone_silent() {
        use Action::{Close, Open};
        assert_eq!(after(&[BORROWED, RETURNED]), (Phase::Closed, vec![Close]));
        assert_eq!(
            after(&[Event::Playing, Event::Stopped, BORROWED, RETURNED]),
            (Phase::Closed, vec![Open, Close, Close])
        );
    }

    #[test]
    fn keeping_what_was_borrowed_doesnt_resume() {
        assert_eq!(after(&[Event::Playing, BORROWED, TAKEN, RETURNED]).0, Phase::Closed);
    }

    const TO_PHONE: Event = Event::Output(Output::Phone);
    const TO_ACCESSORY: Event = Event::Output(Output::Accessory);

    #[test]
    fn moving_to_the_phone_and_back_plays_on() {
        use Action::{Close, Hold, LetGo, Open};
        let moved = [Event::Playing, TO_PHONE];
        assert_eq!(after(&moved), (Phase::OnPhone, vec![Open, Close, LetGo]));
        assert_eq!(
            after(&[&moved[..], &[TO_ACCESSORY, Event::Playing]].concat()),
            (Phase::Open, vec![Open, Close, LetGo, Hold, Open])
        );
    }

    #[test]
    fn sound_on_the_phone_leaves_the_accessory_alone() {
        let used = [TO_PHONE, Event::Playing, TAKEN, BORROWED, Event::Stopped];
        assert_eq!(after(&used), (Phase::OnPhone, vec![Action::LetGo]));
    }

    #[test]
    fn moving_an_interrupted_player_to_the_phone_resumes_it() {
        use Action::{Close, LetGo, Open, Pause, Resume};
        assert_eq!(
            after(&[Event::Playing, BORROWED, Event::Stopped, TO_PHONE, RETURNED]),
            (Phase::OnPhone, vec![Open, Pause, Close, LetGo, Resume, Close])
        );
    }

    #[test]
    fn interruptions_come_from_mode_changes() {
        use ResourceState::{AccessoryBorrowed, AccessoryHas, ControllerHas, Invalid};
        let between = Interruption::between;
        assert_eq!(between(ControllerHas, AccessoryHas), Some(Interruption::Taken));
        assert_eq!(between(ControllerHas, AccessoryBorrowed), Some(Interruption::Borrowed));
        assert_eq!(between(AccessoryBorrowed, ControllerHas), Some(Interruption::Returned));
        assert_eq!(between(AccessoryBorrowed, AccessoryHas), Some(Interruption::Taken));
        assert_eq!(between(AccessoryHas, Invalid), None);
        assert_eq!(between(AccessoryHas, AccessoryHas), None);
    }
}
