# Slipstream Android behaviour checklist

Checked items link to automated coverage. Open items are hands-on checks. Use a parked
bike for switchgear and device checks. Record the phone, Android version, device
and result when checking a release. Change the expectation here when a decision changes.

Run `just slipstream-unit-test` for the JVM checks and `API=33 just slipstream-emulator-test`
for both emulator suites. Use 33, 34, 35, 36 or 37.2. GitHub runs the JVM suite once and
both emulator suites on Android 13–17 before building a release. The emulator tests use
a disposable Google APIs image and reinstall Slipstream.

## Setup and reconnect

- [x] A fresh install distinguishes Developer options off, wireless debugging off and a missing
  pairing. Android 17 hides the developer setting. Only the applicable server issue appears.
  [SetupTest]
- [x] Allow requests the required permissions. Android 14+ can grant limited photo access; the
  warning stays until photo access is usable. Without it, home falls back to the built-in wallpaper.
  A connected server grants permissions without a dialog. [SetupTest], [ServerTest]
- [x] Pair opens Developer options and the pairing dialog. Slipstream pairs with Android, starts
  the server and connects again after stopping both processes. [WirelessPairingTest]
- [ ] **Service stopped** Tap Start with wireless debugging unreachable. A loading indicator replaces
  Start until the attempt finishes. The error explains why and offers Retry and Report issue. Restore
  connectivity and tap Retry. The indicator returns, then the issue clears when the service connects.
- [x] A failed code allows another attempt. A second code during pairing is ignored. The manual
  path offers notification input. [PairingTest]
- [x] While listening with the server down, a paired phone watches for Wi-Fi, including networks
  without internet. The watch stops once the server connects or listening stops. [ServerWifiTest]
- [ ] **Reboot away from Wi-Fi** Unlock the paired phone and join Wi-Fi without opening Slipstream.
  Check the server starts without waiting for the 30 s retry. Repeat with the device’s Wi-Fi first.
- [x] An update keeps the server. Clearing data or reinstalling refuses the previous server.
  [ServerTest]
- [x] Slipstream listens for devices with full or selected photo access, and again after an update
  without being opened. [ListeningServiceTest], [ListeningTest]
- [x] Home, the notification and the tile only say Ready to connect while both Bluetooth services
  are up. Until then they say it's starting, or list the setup issue in the way.
  [HomeStateTest], [NoticeTest]
- [x] On Android 16 and later the connection notification requests Live Update promotion while
  streaming. The request ends with the stream. [NoticeNotificationTest], [LiveUpdateTest]
- [ ] **Live Update** With Live Updates allowed, connect a device. Check for promotion in the
  notification shade and a status bar chip. Disconnect and check the ordinary notification returns.
- [x] Setup is checked as Bluetooth, permissions, developer settings, the network, the server or
  Android Auto change. With nothing to set up there are no other checks; a fix Android doesn't
  announce is looked for every few seconds while it's needed. [SetupWatchTest], [SetupIssueTest]
- [x] Failing to start, stopping by itself or failing to register with Bluetooth for 10 s is an
  error, not a setup issue: a card on home with the reason, Retry and Report issue, an alerting
  notification, and Error on the tile. A failed connection uses the same card. [ListeningTest],
  [ErrorCardTest], [HomeStateTest]
- [x] If Android blocks a foreground service start, the alert says Open Slipstream to resume
  listening. Tapping Open takes you to home for another attempt. [ListeningTest]
- [x] Where Android denies Slipstream's service INJECT_EVENTS, or refuses a touch or key, home warns
  that touch and buttons are blocked and still says Ready to connect. [HomeStateTest]
- [x] The server grants Slipstream secure settings, to keep USB debugging and wireless debugging on.
  Where the phone refuses, setup warns that the service can't be kept running, home still says Ready
  to connect, and the grant is tried again until it takes. [ServerTest], [SettingsGrantTest], [HomeStateTest]
- [ ] **Realme, OPPO or OnePlus phone** That warning shows with Disable permission monitoring off, and
  goes within a minute of turning it on.
- [ ] **HyperOS phone** The warning shows with USB debugging (Security settings) off, and goes once
  it's on.
- [ ] **Phone** On a fresh install check the accessibility consent flow and manual notification
  reply separately. Enter a wrong code, then a fresh valid one. Reboot, reconnect to Wi-Fi
  and verify the service comes back without another pairing.

The automatic pairing scenario grants notification and secure settings permissions so the app
can enable its reader. Android supplies the pairing dialog and performs the pairing. The runner
opens the classic ADB port before instrumentation because restarting adbd interrupts the test.
The process restart check does not exercise a phone reboot.

## D-pad and focus on home

- [x] Arrows move to the nearest target in the direction pressed, preferring targets in line.
  Next and Previous step through panes, then along the navbar. [HomeNavigationTest]
- [x] The first arrow highlights the first target. Moving from a pane to the navbar lands on
  the first taskbar entry, or Apps if empty. [HomeNavigationTest], [HomeKeysTest]
- [x] Select or a touch enters a pane. Touching the navbar or the gap leaves the entered
  pane unchanged. [HomeKeysTest]
- [x] An entered app receives keys. Other docked apps cannot take them. Entering a widget
  routes keys to home. [DockingTest], [HomeNavigationTest], [HomeKeysTest]
- [x] Home leaves an entered pane. Back leaves a widget, goes to an entered app, or clears
  the highlight when nothing is entered. [HomeKeysTest], [HomeNavigationTest]
- [x] A Back that reaches home leaves it open. [HomeKeysTest]
- [x] A fullscreen app or open drawer gets the d-pad and clears the highlight.
  [HomeNavigationTest]
- [x] Highlighting leaves the neighbour unchanged. Entering keeps focus and dims the other pane.
  Covering home suppresses both effects. [HomeLayoutTest]
- [ ] **Device** Enter a widget and move to each boundary. Focus must stay inside it.
  Check the highlighted outline and light wash, the outline without wash after entry, dimmed
  neighbours, faded navbar and circular taskbar focus rings.

## Long-press middle

- [x] Holding the middle for about 0.6 s focuses Home, or Apps when already home. A tap sends
  Select on release. Arrows pass through as held for repeat. [PressesTest], [HomeKeysTest]
- [x] Left goes to Back, right along the taskbar and up into the panes on home.
  [HomeNavigationTest], [HomeKeysTest]
- [x] Select acts on the focused button. Back, another hold or 8 s idle restore the prior
  focus, including an entered pane. [HomeNavigationTest], [HomeKeysTest]
- [x] Apps can close the open drawer. Releases follow the destination of their presses.
  [HomeNavigationTest], [HomeKeysTest]
- [x] Focusing the navbar holds it open over an immersive app. [NavbarLookTest]
- [ ] **Switchgear** Repeat the tap, hold, arrow repeat and release checks on the bike while
  switching between an app, a widget and the drawer. Check that no key stays down.

## Taskbar, navbar and status bar

- [x] Favourites come first in slot order. Open favourites appear once. New apps join the end,
  existing entries keep their places and the least recent drop off at capacity. [TaskbarTest]
- [x] An entry identifies the app to open. Selecting a docked app makes it fullscreen.
  An existing task is raised. A launch less than 5 s old is left to start. [TaskbarTest],
  [DockingTest], [DockTest]
- [x] The drawer opens and closes over the current app. The launcher stays out of the list of
  recent apps used by the taskbar. [DockTest]
- [x] Home becomes Apps on home. Apps again or Home closes the drawer. [HomeKeysTest]
- [x] Auto places the bar at the bottom in portrait and left in landscape. Bottom, Left,
  Right and Top stay fixed. Turning the bar off removes its strip. [HomeLayoutTest]
- [x] Home uses the dock appearance. A fullscreen app uses the flat bar. A vertical or
  immersive flat bar is solid. [NavbarLookTest]
- [x] The status bar spans the top, above the navbar on any edge and above apps. Each bar has
  its size. [HomeLayoutTest], [DockTest]
- [x] Only one bar shows a module, spacers aside. Turning a bar off frees its modules. Turning
  the status bar back on drops the ones the navbar has. [BarModulesTest]
- [ ] **Device** Check the status bar's black corners meet the screen's edges, and its text
  reads at a glance.
- [ ] **Device** Open a favourite by touch, switch tasks and check the blue ring follows the
  top app. Return home without restarting home. With the navbar off, verify the taskbar is absent.
- [ ] **Device** Check that a horizontal bar floats over a non-immersive app and a side bar
  sits beside it. Check solid bars span the full edge.

## Immersive

- [x] An immersive fullscreen app collapses the unfocused, unrevealed bar. [NavbarLookTest]
- [x] The status bar hides with the navbar and leaves no grip. A swipe from the navbar's grip or
  down from the top shows both. [NavbarTouchTest]
- [x] On each edge, a swipe may start up to 32 dp inward of the grip and must travel 40 dp
  inward. Short, outward and sideways motion fail. The reveal lasts 5 s from the last use.
  [HomeLayoutTest]
- [ ] **Device** Tap the centred grip and swipe from each edge. The bar must overlay the app
  without resizing it.

## Home layout and docks

- [x] The split steps through 0, ¼, ⅓, ½, ⅔, ¾ and 1. Auto follows the long axis.
  Horizontal and Vertical override it. A single app tile fills the display. [HomeLayoutTest]
- [x] A docked app opens in its pane and returns there after Back even if Android keeps
  its task hidden, but not over an app opened meanwhile. [DockingTest], [DockTest], [NavbarTouchTest]
- [x] A task the docked app opens fullscreen goes in its pane too. [DockTest]
- [x] The launcher is excluded from the phone's recents. [HomeLayoutTest]
- [ ] **Phone and device** Check Auto uses the last connected device's orientation. Start a
  session with an app in front on the phone. It must stay there. Check recents after disconnect.

## Phone remote

- [x] Rows hold at most two modules. Navigation and favourites each occupy a separate row.
  Spare height is shared around and between rows. [PhoneRemoteTest]
- [x] The grid rejects overlap. Switching from d-pad to controller buttons allocates distinct
  mappings or refuses the change when full. Text, icons and colours survive saving.
  [PhoneRemoteTest]
- [x] Apps opens the phone drawer. Favourites use only the rows needed and page when full.
  Disconnect in the app bar asks first and Cancel keeps the session. [RemoteScreenTest],
  [PhoneRemoteTest]
- [x] Dimming and automatic brightness default on. After 10 s untouched, the idle setting is
  33% of active brightness by default. Touch restores brightness and restarts the timer.
  [PhoneRemoteTest], [RemoteDimTest]
- [x] Unconnected home stays awake for 2 minutes after the last touch. A live session keeps
  it awake. [PhoneRemoteTest]
- [x] Loading, failure and a loaded value are distinct. A pending setup check shows as loading.
  Stale results cannot overwrite a newer request. [HomeStateTest], [LoadableTest], [RefreshedTest]
- [x] A keyboard still up from the app before doesn't move or squeeze the remote. [RemoteScreenTest]
- [x] The remote and a preview follow which app is on the device's display. [TopAppTest]
- [x] Updates report download progress, ignore duplicate requests and return to idle after
  failure or installation. [UpdatesInstallTest]
- [x] Updates lists every version the channel offers, newest first: Stable the stable ones, Beta the
  betas too, Dev everything. Each dev build is listed once. Only a newer build is offered as an
  update. [UpdatesListTest]
- [x] Updates checks every channel when opened, and again from its action bar.
  [VersionsScreenTest]
- [x] Installing shows the download's progress in place of the button, for that version only.
  [VersionsScreenTest]
- [x] A version's page shows its changes, and Install unless it's the installed one. A failed check
  says so. [VersionsScreenTest]
- [x] Any build from 200 on can be installed over any other, keeping settings. Older ones offer a
  download, as Android refuses them until Slipstream is uninstalled. [UpdatesListTest],
  [OlderBuildTest], [VersionsScreenTest]
- [ ] **Phone** Open an older version from Updates, read its changes and install it, with and without
  Slipstream's service running. It reopens as that build with settings kept, and offers the newer one.
- [ ] **Phone and device** Check system navigation stops growing at its maximum size and
  Home becomes Apps when home is shown. Check a round d-pad and a cross in button mode.
  Verify each mapped key produces one down and up on the virtual keyboard, including cancellation.
  Check Apps is first with several favourites and confirm Disconnect ends the session.
- [ ] **Phone** Delay updates, weather and drawer loading. Each shows progress until the result
  arrives. Check automatic dimming and touch recovery under changing ambient light.

## Devices and streaming

- [x] The waiting card offers every nearby disabled or unpaired device. Disabled devices have
  distinct notification identities and connect actions. [NearbyDevicesTest], [DeviceNoticeTest]
- [x] Slipstream scans only while its screen is open. [ListeningServiceTest]
- [x] A scan only asks for services of nearby devices that could be a CarPlay device, by class and
  name. Phones, computers, toys and nameless unclassified devices are left alone. [ServiceProbeTest]
- [x] An enabled device is Slipstream's; others are left to Android Auto. While an enabled device
  takes Android Auto, or lists too little to tell, Android Auto can't use Bluetooth while Slipstream
  listens in Slipstream mode, as it takes a device the moment it links. That holds after Android
  resets its permissions, and ends as soon as Slipstream is disabled, or a minute after it dies or is
  uninstalled. With no such device Android Auto isn't touched. [TurnTest], [BlockAndroidAutoTest]
- [x] Supports Android Auto, on each device's page, shows what was detected, or that nothing has been
  yet. Setting it replaces that, and detection never changes it back. Off, an enabled device doesn't
  need the block, and a disabled one isn't left to Android Auto. [DeviceAndroidAutoTest], [TurnTest]
- [x] A device is unset until the user enables or disables it: its switch shows off, CarPlay stays
  up for it and enabling it is offered. [DeviceAndroidAutoTest], [TurnTest]
- [x] It's another device's turn once one links that isn't enabled and takes Android Auto, or that the
  user disabled and may. An enabled device or one being paired comes first, a session isn't interrupted, and
  an intercom changes nothing. [TurnTest]
- [ ] **Left to Android Auto** With a device enabled, link a disabled one that takes Android Auto. The
  block lifts, Android Auto restarts and projects to it within about 20 s, and home says so. With Android
  Auto running over USB, it isn't restarted. The block returns a minute after the device has gone.
- [ ] **Use Slipstream** On a device left to Android Auto, it enables the device, ends Android Auto's
  session and connects. A device without CarPlay doesn't offer it.
- [ ] **Device that doesn't come back** Reset to connect it, a device that hasn't linked again in 15 s
  is dialled once. Home is back to Ready to connect 15 s after that.
- [ ] **Device without Bluetooth audio** Android has nothing to reconnect it by, so after a reset it's
  dialled 2 s after its link drops, unless it has linked again. [ReconnectsTest]
- [x] Slipstream withdraws its CarPlay records while a device is left to Android Auto. It stays
  left to it until its hold expires. Projection renews the hold and the stored hold survives an app
  restart. [TurnTest], [HoldTest], [HoldStoreTest]
- [x] Where Android denies the shell MANAGE_APP_OPS_MODES, Android Auto is disabled as an app instead,
  so it doesn't work over USB either until unblocked. Home asks first, and General in Settings has the
  choice from then on. Android Auto that someone else disabled stays disabled. [AndroidAutoBlockTest],
  [ShellBlockTest]
- [x] Where Android refuses both, home warns that wireless Android Auto can't be blocked, while an
  enabled device may take it, and still says Ready to connect. [AndroidAutoBlockTest], [HomeStateTest]
- [ ] **ColorOS phone** With permission monitoring on, home asks to disable Android Auto, or the
  warning shows. With Disable permission monitoring on, only its Bluetooth is blocked.
- [ ] **Android Auto unblocked** Android Auto can use Bluetooth again once the profile is in Android
  Auto mode.
- [x] An iAP channel only starts a session once the device speaks on it, whoever opened it.
  [IapChannelTest]
- [ ] **Device that dials in** It has 4 s from linking before Slipstream dials it, or 8 s after
  Slipstream reset the link.
- [ ] **Device that dials in as Slipstream dials it** The session uses the channel the device speaks on
  first, and the other stays open until the session ends.
- [ ] **Device that calls RFCOMM channel 1** Android refuses its call, and it takes ours before it
  hangs up, connecting on its first link.
- [x] Session notices offer Disconnect. Failures offer retry and stop. [NoticeTest]
- [ ] **Device that can't sign** A device that answers the authentication challenge with an empty
  signature still connects if it sends its Wi-Fi details. After 10 s without them, or if it drops
  the link, the failed authentication error shows and it isn't reconnected until Retry.
- [x] The device is told the phone's real Bluetooth address, from the Bluetooth service, the
  settings or the last one read, whichever has it. A placeholder counts as not having it.
  [PhoneAddressTest]
- [ ] **Real device** Once streaming, the device is asked to drop the phone's Bluetooth, and the
  session carries on over Wi-Fi without it. After the session it reconnects as before.
- [ ] Without a real address, a failed authentication says the address couldn't be read.
- [x] The device is told the phone's real Wi-Fi address on its network, from the first source that
  has it, the last being the one it had there before. A placeholder counts as not having it.
  [MacLookupTest], [SavedWifiTest], [AccessoryWifiTest]
- [ ] Without a real Wi-Fi address the device is told the placeholder, which some accept. If it doesn't
  stream, the error says the address couldn't be read.
- [x] The phone's Wi-Fi switches over to the device's. Where Android won't let the shell do that, as
  on 13 and 14, Slipstream joins alongside the phone's network and Android asks to approve it.
  [PrimaryJoinTest], [AccessoryWifiTest]
- [x] A device's Wi-Fi details are saved once the phone has switched over to it, out of backups, logs
  and reports. Disabling the device or failing to join forgets them. [SavedWifiTest]
- [x] The phone switches to a device's saved Wi-Fi as soon as Bluetooth links, and the session carries
  on with that if the device sends the same details. If they differ, it joins what the device sent.
  It never turns Wi-Fi on for this, nor asks to approve it. [AccessoryWifiTest]
- [x] Each Bluetooth link joins the saved Wi-Fi afresh, and a session still waiting on it gets the full
  30 s. [AccessoryWifiTest]
- [ ] **Bike switched off** Slipstream doesn't link to it again as it shuts down, and the phone stays on
  its Wi-Fi. A device that ends the stream with Bluetooth already down gets 12 s to go or link by
  itself; after any other end, Slipstream reconnects at once.
- [ ] **Bike switched off and straight back on** The stream starts on the first try.
- [ ] **Link without a session** If no session starts within 20 s of linking, or 6 s of unlinking, the
  phone goes back to its Wi-Fi, and that device isn't joined early again until it has streamed.
- [ ] **Bluetooth beside the early join** The device dials in, or takes our dial, no later than without
  saved details.
- [ ] **Android 13 or 14 phone and device** The approval shows on the first connection only, and
  video holds up with both networks connected.
- [x] Available emulator encoders produce frames and exercise format fallback. [EncoderTest]
- [x] From Android 14, apps on the device's display keep drawing with the phone asleep, its
  always-on display included. [FrameRateTest]
- [x] An app that won't take its bounds is asked 8 times in a row, then every 5 s. [AttemptsTest]
- [x] Every 5 s a session logs frame rates, touches lost or slow, task resizes, heat and free
  memory, to Sentry too where reports are on. [StreamStatsTest], [ServerStatsTest]
- [x] At scale 1 Android Auto has a keyboard on any device. [AaPictureTest]
- [ ] **Android Auto keyboard** Tap Search in Maps at scale 1. The keyboard opens on the device.
  Repeat in the preview, where touches land where they're drawn. Raise the scale until it's too
  large for the keyboard. The device's settings warn, in Android Auto mode only.
- [ ] **Preview after a mode change** Switch a profile to Android Auto as its settings open. Its
  preview doesn't show Slipstream's home.
- [x] Media, games, navigation prompts and the assistant play on the device's speakers. Calls,
  rings, alarms and notifications don't. [MediaPlaybackTest]
- [ ] **Sound on demand** With the device's radio on, play music on the phone. It moves to the
  device's speakers, with nothing heard from the phone. Skip a track, and it stays there. Pause, and
  the radio is back within 10 s.
- [x] Sound on the device ignores the phone's volume. Media volume at 0 is lifted to its lowest step
  for the session, then put back. [ShellAudioTest]
- [x] The phone's music pauses when the device disconnects or Slipstream dies, but plays on where the
  device refuses sound. [ShellAudioTest]
- [ ] **Start of a song** With nothing playing for 10 s, play a song from its start. The device plays
  it from the first note.
- [ ] **Sound at disconnect** Disconnect with the phone's music on the device. The music pauses, with
  nothing heard from the phone. Repeat by updating Slipstream, and with a device that takes no
  sound, where it plays on.
- [ ] **Device takes the sound** With the phone's music on the device, switch to its radio. The
  music pauses, and stays paused until played again. After a short interruption it resumes.
- [x] Each device's settings choose where the phone's sound goes, the device unless changed, and it's
  kept. Where the device can't play it, Phone shows as picked and Device can't be, once it has
  connected. [SoundOutputTest]
- [ ] **Sound on the phone** With music on the device, set its Sound to Phone. About a second later the
  music plays on from the phone, or its headset, at the phone's volume, and the device's radio is back.
  Set it to Device, and the music moves back. Reconnect with Phone set: nothing plays on the device, and
  disconnecting doesn't pause the music.
- [ ] **Two devices** Check each nearby device has its own button and each disabled device
  has a separate notification. Act on one and check the other stays available.
- [ ] **Phone and device** Connect, verify live video and input, disconnect and reconnect.
  Check the session display turns off between connections. Repeat after a phone reboot.

[AndroidAutoBlockTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/AndroidAutoBlockTest.kt
[ShellAudioTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ShellAudioTest.kt
[SoundOutputTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/SoundOutputTest.kt
[ShellBlockTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ShellBlockTest.kt
[AttemptsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/AttemptsTest.kt
[BlockAndroidAutoTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/BlockAndroidAutoTest.kt
[BarModulesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/BarModulesTest.kt
[FrameRateTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/FrameRateTest.kt
[NavbarTouchTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/NavbarTouchTest.kt
[ServiceProbeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ServiceProbeTest.kt
[ServerStatsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ServerStatsTest.kt
[StreamStatsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/StreamStatsTest.kt
[DockTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/DockTest.kt
[DockingTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/DockingTest.kt
[EncoderTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/EncoderTest.kt
[ErrorCardTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ErrorCardTest.kt
[ListeningServiceTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/ListeningServiceTest.kt
[IapChannelTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/IapChannelTest.kt
[ReconnectsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ReconnectsTest.kt
[LiveUpdateTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/LiveUpdateTest.kt
[ListeningTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ListeningTest.kt
[HoldStoreTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HoldStoreTest.kt
[HoldTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HoldTest.kt
[TurnTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/TurnTest.kt
[DeviceAndroidAutoTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/DeviceAndroidAutoTest.kt
[HomeKeysTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/HomeKeysTest.kt
[HomeLayoutTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HomeLayoutTest.kt
[HomeNavigationTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HomeNavigationTest.kt
[HomeStateTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HomeStateTest.kt
[AaPictureTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/aa/AaPictureTest.kt
[LoadableTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/LoadableTest.kt
[MediaPlaybackTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/MediaPlaybackTest.kt
[MacLookupTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/MacLookupTest.kt
[NavbarLookTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NavbarLookTest.kt
[NearbyDevicesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NearbyDevicesTest.kt
[NoticeNotificationTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NoticeNotificationTest.kt
[NoticeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NoticeTest.kt
[PairingTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PairingTest.kt
[PhoneRemoteTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PhoneRemoteTest.kt
[AccessoryWifiTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/AccessoryWifiTest.kt
[SavedWifiTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SavedWifiTest.kt
[PrimaryJoinTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PrimaryJoinTest.kt
[PressesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PressesTest.kt
[RefreshedTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/RefreshedTest.kt
[RemoteDimTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/RemoteDimTest.kt
[PhoneAddressTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PhoneAddressTest.kt
[RemoteScreenTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/RemoteScreenTest.kt
[ServerWifiTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ServerWifiTest.kt
[ServerTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/ServerTest.kt
[SetupTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/SetupTest.kt
[SettingsGrantTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SettingsGrantTest.kt
[SetupIssueTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SetupIssueTest.kt
[SetupWatchTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/SetupWatchTest.kt
[TopAppTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/TopAppTest.kt
[TaskbarTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/TaskbarTest.kt
[DeviceNoticeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/DeviceNoticeTest.kt
[UpdatesInstallTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/UpdatesInstallTest.kt
[UpdatesListTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/UpdatesListTest.kt
[VersionsScreenTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/VersionsScreenTest.kt
[OlderBuildTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/OlderBuildTest.kt
[WirelessPairingTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/WirelessPairingTest.kt
