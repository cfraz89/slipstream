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
- [x] A failed code allows another attempt. A second code during pairing is ignored. The manual
  path offers notification input. [PairingTest]
- [x] An update keeps the server. Clearing data or reinstalling refuses the previous server.
  [ServerTest]
- [x] Slipstream listens for devices with full or selected photo access, and again after an update
  without being opened. [ListeningServiceTest], [ListeningTest]
- [x] Home, the notification and the tile only say Ready to connect while both Bluetooth services
  are up. Until then they say it's starting, or list the setup issue in the way.
  [HomeStateTest], [NoticeTest]
- [x] Failing to start, stopping by itself or failing to register with Bluetooth for 10 s is an
  error, not a setup issue: a card on home with the reason, Retry and Report issue, an alerting
  notification, and Error on the tile. A failed connection uses the same card. [ListeningTest],
  [ErrorCardTest], [HomeStateTest]
- [x] Where Android denies Slipstream's service INJECT_EVENTS, or refuses a touch or key, home warns
  that touch and buttons are blocked and still says Ready to connect. [HomeStateTest]
- [ ] **HyperOS phone** The warning shows with USB debugging (Security settings) off, and goes once
  it's on.
- [ ] **Phone** On a fresh install check the accessibility consent flow and manual notification
  reply separately. Enter a wrong code, then a fresh valid one. Reboot, reconnect to Wi-Fi
  and verify the service comes back without another pairing.

The automatic pairing scenario grants notification and secure settings permissions so the app
can enable its reader. Android supplies the pairing dialog and performs the pairing. The runner
opens the classic ADB port before instrumentation because restarting adbd interrupts the test.
The process restart check does not exercise a phone reboot.

## Overlay

- [x] It shows with no app on the display, and can't be closed then. An app left on the display
  carries on in the next session. [OverlayTest], [OverlayNavigationTest]
- [x] It fills the display but for the status bar. The navbar fades out under it and is back as it
  closes. [NavbarLookTest], [OverlayTest]
- [x] Its menu bar goes along the navbar's edge, or where Auto puts it with the navbar off.
  [HomeLayoutTest]
- [x] The middle opens it over an app, then goes round Apps, All apps, Notifications and Media. It
  always opens on Apps. [OverlayNavigationTest], [OverlayTest]
- [x] Up and down go through the menu's list, and wrap. Held, they repeat. [OverlayNavigationTest],
  [OverlayTest]
- [x] Right opens the highlighted item. Left closes the overlay from any menu.
  [OverlayNavigationTest], [OverlayTest]
- [x] Apps starts on the last app used of those listed but the one in front, else the first other:
  the middle then right swaps apps. [OverlayNavigationTest], [OverlayTest]
- [x] The highlight follows its item as lists change. Media controls and Clear all leave it open.
  [OverlayNavigationTest]
- [x] It works by place on the pad, whatever the mode. Where the middle selects, the hold or double
  press that opens it goes to the next menu. [MappingsTest]
- [x] Tips wait for what they ask, and skip what the device's buttons can't do. [GuideTest]
- [ ] **Device** With the navbar on each edge and off, check the taskbar's icons fly to their rows
  and back, the navbar grows into the menu bar, and the app shows through, blurred. The highlight,
  menus and rows spring as they move. Touch a menu, an item, outside them and the close button,
  which shows only over an app.

## Switchgear modes

- [x] The CFMoto starts in its factory mapping: up and down step, left is Back, right is Select and
  the middle opens the overlay. In D-pad, arrows are arrows and the middle selects. [MappingsTest]
- [x] Holding the middle for 0.6 s goes to the next mode and does nothing else. With one mode, the
  hold is the mode's. [PressesTest], [MappingsTest]
- [x] Apps start in the first mode and keep the last one used. [MappingsTest]
- [x] A changed built-in mode keeps its place, and resets. Only buttons the device declares are
  offered. A mapping chosen before modes comes first. [MappingsTest]
- [x] A release follows the mapping its press had. [PressesTest]
- [ ] **Switchgear** On the bike, press and hold each button in both modes, in an app and in the
  overlay. Check that no key stays down, the mode shows when it changes, and the settings
  drawing lights as buttons are pressed.

## Taskbar, navbar and status bar

- [x] Favourites come first in slot order. Open favourites appear once. New apps join the end,
  existing entries keep their places and the least recent drop off at capacity. Favourites leave a
  slot for the latest open app. [TaskbarTest]
- [x] An entry identifies the app to open. An existing task is raised. A launch less than 5 s old
  is left to start. [TaskbarTest], [OpeningTest]
- [x] The launcher stays out of the list of recent apps used by the taskbar. [OverlayTest]
- [x] Auto places the bar at the bottom in portrait and left in landscape. Bottom, Left,
  Right and Top stay fixed. Turning the bar off removes its strip. [HomeLayoutTest]
- [x] The bars float over home, the status bar over the overlay too, and are flat and solid beside
  an app. [NavbarLookTest]
- [x] Apps run full screen, with system bar insets where the bars are. Before Android 14 the bars
  are drawn beside the display, and never hide. [AppInsetsTest], [NavbarTouchTest]
- [x] The status bar spans the top, above the navbar on any edge and above apps. Each bar has
  its size. [HomeLayoutTest], [OverlayTest]
- [x] Only one bar shows a module, spacers aside. Turning a bar off frees its modules. Turning
  the status bar back on drops the ones the navbar has. [BarModulesTest]
- [ ] **Device** Check the status bar's black corners meet the screen's edges, and its text
  reads at a glance.
- [ ] **Device** Open a favourite by touch, switch tasks and check the blue ring follows the
  top app. The Slipstream button carries a d-pad badge outside the first mode. With the navbar off, verify the taskbar is absent.
- [ ] **Device** Check solid bars span the full edge.

## Immersive

- [x] An immersive app collapses the unrevealed bars, and the open overlay brings the status bar
  back. [NavbarLookTest]
- [x] The status bar hides with the navbar and leaves no grip. A swipe from the navbar's grip or
  down from the top shows both. [NavbarTouchTest]
- [x] On each edge, a swipe may start up to 32 dp inward of the grip and must travel 40 dp
  inward. Short, outward and sideways motion fail. The reveal lasts 5 s from the last use.
  [HomeLayoutTest]
- [ ] **Device** Tap the centred grip and swipe from each edge. The app shows around the grip, and
  the bar must overlay it without resizing it.

## Home

- [x] A session on a differently shaped device lays home, the overlay and the bars out afresh, over
  an app left open too. [DeviceChangeTest]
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
- [x] Updates report download progress, ignore duplicate requests and return to idle after
  failure or installation. [UpdatesInstallTest]
- [ ] **Phone and device** Check system navigation stops growing at its maximum size and
  its second button opens the overlay. Check a round d-pad and a cross in button mode.
  Verify each mapped key produces one down and up on the virtual keyboard, including cancellation.
  Check Apps is first with several favourites and confirm Disconnect ends the session.
- [ ] **Phone** Delay updates, weather and drawer loading. Each shows progress until the result
  arrives. Check automatic dimming and touch recovery under changing ambient light.

## Devices and streaming

- [x] The waiting card offers every nearby disabled or unpaired device. Disabled devices have
  distinct notification identities and connect actions. [NearbyDevicesTest], [DeviceNoticeTest]
- [x] With Block wireless Android Auto on, as by default, Android Auto can't use Bluetooth while
  Slipstream listens in Slipstream mode, linked or not, even after Android resets its permissions. It
  can again a minute after Slipstream dies or is uninstalled. [BlockAndroidAutoTest]
- [ ] **Android Auto unblocked** Android Auto can use Bluetooth again once Slipstream is disabled, the
  switch is off or the profile is in Android Auto mode.
- [ ] **Android Auto allowed** With the block off, a linked disabled device that takes Android Auto is
  left to it, and Slipstream pauses.
- [x] A paused device stays eligible until its hold expires. Projection renews the hold and
  the stored hold survives an app restart. [HoldTest], [HoldStoreTest]
- [x] Session notices offer Disconnect. Failures offer retry and stop. [NoticeTest]
- [ ] **Device that can't sign** A device that answers the authentication challenge with an empty
  signature still connects if it sends its Wi-Fi details. After 10 s without them, or if it drops
  the link, the failed authentication error shows and it isn't reconnected until Retry.
- [x] The device is told the phone's real Bluetooth address, from the Bluetooth service, the
  settings or the last one read, whichever has it. A placeholder counts as not having it.
  [PhoneAddressTest]
- [ ] Without a real address, a failed authentication says the address couldn't be read.
- [x] The device is told the phone's real Wi-Fi address on its network, from the first source that
  has it. A placeholder counts as not having it. [MacLookupTest]
- [x] The phone's Wi-Fi switches over to the device's. Where Android won't let the shell do that, as
  on 13 and 14, Slipstream joins alongside the phone's network and Android asks to approve it.
  [PrimaryJoinTest], [AccessoryWifiTest]
- [ ] **Android 13 or 14 phone and device** The approval shows on the first connection only, and
  video holds up with both networks connected.
- [x] Available emulator encoders produce frames and exercise format fallback. [EncoderTest]
- [x] From Android 14, apps on the device's display keep drawing with the phone asleep, its
  always-on display included. [FrameRateTest]
- [x] Every 5 s a session logs frame rates, touches lost or slow, task checks, heat and free
  memory, to Sentry too where reports are on. [StreamStatsTest], [ServerStatsTest]
- [x] At scale 1 Android Auto has a keyboard on any device. [AaPictureTest]
- [ ] **Android Auto keyboard** Tap Search in Maps at scale 1. The keyboard opens on the device.
  Repeat in the preview, where touches land where they're drawn. Raise the scale until it's too
  large for the keyboard. The device's settings warn, in Android Auto mode only.
- [ ] **Preview after a mode change** Switch a profile to Android Auto as its settings open. Its
  preview doesn't show Slipstream's home.
- [ ] **Two devices** Check each nearby device has its own button and each disabled device
  has a separate notification. Act on one and check the other stays available.
- [ ] **Phone and device** Connect, verify live video and input, disconnect and reconnect.
  Check the session display turns off between connections. Repeat after a phone reboot.

[BlockAndroidAutoTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/BlockAndroidAutoTest.kt
[BarModulesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/BarModulesTest.kt
[FrameRateTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/FrameRateTest.kt
[NavbarTouchTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/NavbarTouchTest.kt
[ServerStatsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ServerStatsTest.kt
[StreamStatsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/StreamStatsTest.kt
[DeviceChangeTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/DeviceChangeTest.kt
[GuideTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/GuideTest.kt
[MappingsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/MappingsTest.kt
[OverlayNavigationTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/OverlayNavigationTest.kt
[OverlayTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/OverlayTest.kt
[OpeningTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/OpeningTest.kt
[AppInsetsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/AppInsetsTest.kt
[EncoderTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/EncoderTest.kt
[ErrorCardTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ErrorCardTest.kt
[ListeningServiceTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/ListeningServiceTest.kt
[ListeningTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ListeningTest.kt
[HoldStoreTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HoldStoreTest.kt
[HoldTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HoldTest.kt
[HomeLayoutTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HomeLayoutTest.kt
[HomeStateTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HomeStateTest.kt
[AaPictureTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/aa/AaPictureTest.kt
[LoadableTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/LoadableTest.kt
[MacLookupTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/MacLookupTest.kt
[NavbarLookTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NavbarLookTest.kt
[NearbyDevicesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NearbyDevicesTest.kt
[NoticeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NoticeTest.kt
[PairingTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PairingTest.kt
[PhoneRemoteTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PhoneRemoteTest.kt
[AccessoryWifiTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/AccessoryWifiTest.kt
[PrimaryJoinTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PrimaryJoinTest.kt
[PressesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PressesTest.kt
[RefreshedTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/RefreshedTest.kt
[RemoteDimTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/RemoteDimTest.kt
[PhoneAddressTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PhoneAddressTest.kt
[RemoteScreenTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/RemoteScreenTest.kt
[ServerTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/ServerTest.kt
[SetupTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/SetupTest.kt
[TaskbarTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/TaskbarTest.kt
[DeviceNoticeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/DeviceNoticeTest.kt
[UpdatesInstallTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/UpdatesInstallTest.kt
[WirelessPairingTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/WirelessPairingTest.kt
