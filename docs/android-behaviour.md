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
- [x] Setup is checked as Bluetooth, permissions, developer settings, the network, the server or
  Android Auto change. With nothing to set up there are no other checks; a fix Android doesn't
  announce is looked for every few seconds while it's needed. [SetupWatchTest], [SetupIssueTest]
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

## Dash

- [x] It shows with no app on the display, and can't be closed then. An app left on the display
  carries on in the next session. [DashTest], [DashNavigationTest]
- [x] Where Android ended that app between the sessions, the dash is open over it, as it may come
  back blank. [DeviceChangeTest]
- [x] Where a crash took home off the display, the next session starts it again. [DeviceChangeTest]
- [x] It fills the display but for the status bar. The navbar fades out under it and is back as it
  closes. [NavbarLookTest], [DashTest]
- [x] Its menu bar goes along the navbar's edge, or where Auto puts it with the navbar off. Its
  background reaches the display's edges. [HomeLayoutTest]
- [x] The menus' labels are under their icons, or beside them down the side of a display of compact
  height or along one of expanded width. [DeviceChangeTest]
- [x] Until its type is chosen, a device with up and down but not left and right is taken for a
  dial, unless its maker's pad fits. [SwitchgearTypeTest]
- [x] Pressing a dial with no Back or Home button twice opens the dash, then goes to the next
  menu. A dial comes with only Navigation, as it can't go left or right. [MappingsTest]
- [x] Its menus are Shortcuts, Apps, Notifications, Media and Settings. It always opens on Shortcuts. The next menu after the last closes it over an app, else
  they go round. [DashNavigationTest], [DashTest]
- [x] At the bottom, or the top with the menu bar at the bottom, is the mapping in use, in the same
  words as on the Switchgear mapping page wherever the dash is. What opens the dash is Open/cycle
  dash where it also changes menu, else Open/hide dash, with Hold: Hide dash where holding it does.
  [MappingsTest]
- [x] Its buttons follow the mode. In Navigation the middle goes to the next menu, right selects,
  left is Back, and holding the middle closes it. As a D-pad left and right change menu, the middle
  selects, and what opened it closes it. Without left and right, what opens it goes to the next menu,
  and held closes it. [MappingsTest]
- [x] It has layers. Back goes from a menu's items to the menu bar, which is highlighted in their
  place, and from there closes the dash over an app. In the menu bar up and down change menu, going
  round, and select goes into one with items. [DashNavigationTest], [DashTest]
- [x] Up and down go through the menu's list, and wrap. Held, they repeat, faster after a second.
  [DashNavigationTest], [DashTest]
- [x] Shortcuts starts on the last app used of those listed but the one in front, else the first
  other, so opening the dash then selecting swaps apps. [DashNavigationTest], [DashTest]
- [x] Beside the shortcuts is how the highlighted app last looked on the display, else in the phone's
  recents, or its icon where it's in neither or forbids screenshots. [DashTest]
- [x] The highlight follows its item as lists change. [DashNavigationTest]
- [x] Media is a player: up is the previous track, select plays or pauses and down is the next
  track, with no highlight. With nothing playing, play asks Android for the last player.
  [DashNavigationTest]
- [x] Notifications are grouped as on the phone, each conversation on its own. One saying a single
  thing opens; others expand to their messages, Open, and Mark as read or Dismiss.
  [NotificationGroupTest]
- [x] Settings has Switchgear mapping, for a device with buttons, Theme, Scale and Disconnect. Select
  goes into one, starting on what's in use, and Back or choosing returns to its row. Theme and
  Disconnect open under their rows; Switchgear mapping is a page. The navbar's Back leaves one before closing the dash.
  [DashNavigationTest], [DashTest], [PhoneDashTest]
- [x] Switchgear mapping shows each mode with what every button does in it. Choosing one goes back to the app
  and names the mode. [DashNavigationTest], [DashTest]
- [x] Theme is Light, Dark or System, kept per device. Android has no theme per display, so it's the
  phone's too until the session ends, when the phone gets its setting back, schedules included,
  unless it was changed on the phone meanwhile. The dash, home and bars follow it, and the phone
  remote stays dark. [QuickSettingsTest], [DashTest], [PhoneDashTest]
- [x] Scale is the device's, from 0.25× to 3×: up is larger and down smaller, in steps of 0.25,
  until select or Back. The dash stays where it is as the display reopens at the new scale.
  [QuickSettingsTest], [DashNavigationTest], [DashTest]
- [x] Disconnect asks first. [DashTest]
- [ ] **Device** Step the scale with an app open: the display changes about 1.5 s after the last step.
  Choose each theme, end the session and check the phone's returns. Disconnect from the dash.
- [ ] **Device** Open, mark as read and dismiss a real conversation, and Clear all. Play, pause and
  skip in a real player, and resume it once Android has dropped it.
- [ ] **Device** With the navbar on each edge and off, check the taskbar's icons fly to their rows
  and back, the navbar grows into the menu bar, and the app shows through, blurred. The highlight,
  menus and rows spring as they move. A menu's items are in the middle, scrolling where they don't
  fit. Touch a menu, an item, outside them and the lit logo,
  which shows only over an app.

## Switchgear

- [x] A device's type of switchgear, with the buttons it has and how they're drawn, comes from its
  model, else from the buttons it declares, a stick being four arrows. Where those fit several, the
  likeliest is used, and the settings ask which it is. The user's choice wins while it fits.
  [SwitchgearTypeTest], [MappingsTest]
- [x] In the drawing, each label's line starts on its button, and a tap picks the button under it, else
  the nearest. Buttons off the pad are drawn as keys under it, in pairs, with the track keys together.
  An arrow the device can't send is faint, with no label. [IllustrationTest]
- [x] The CFMoto starts in Navigation, its factory mapping: up and down step, left is Back, right is
  Select and the middle opens the dash at once. In D-pad, arrows are arrows, the middle selects,
  and held for 0.6 s opens the dash. [MappingsTest], [PressesTest]
- [x] The mode changes in the dash's Settings, under Switchgear mapping, or with the bar's Button mode module. Apps
  start in the first mode and keep the last one used, and coming to one with another mode names it.
  Android Auto always uses the first. [MappingsTest]
- [x] Built-in mappings can't be changed, renamed or removed, only copied. Adding a mapping asks
  which to start from, or blank, with nothing on its buttons. Custom ones are shared by devices with the same type of switchgear, and
  each device keeps its order of them. A mapping chosen before modes comes first. [MappingsTest]
- [x] A custom mapping's buttons can also send media, volume, call, keyboard, function and controller
  keys, and app keys, which Android gives no meaning. In the dash, buttons off the pad keep their
  media and volume keys. In Android Auto mode the phone takes the media and volume keys that Android
  Auto doesn't, and other keys it doesn't take do nothing. Volume keeps stepping while its button is
  held. [MappingsTest], [DashTest]
- [ ] **Device** Map the headset button, and answer and end a call. Bind an app key in an app with key
  settings.
- [x] Buttons for the next and previous track skip tracks, in the dash too, unless a mode maps
  them to something else. [MappingsTest]
- [x] A release follows the mapping its press had. [PressesTest]
- [ ] **Switchgear** On the bike, press and hold each button in both modes, in an app and in the
  dash. Check that no key stays down, the mode shows when it changes, and the settings
  drawing lights as buttons are pressed, and a dial's turns. Tap a button or its label in a custom
  mapping to change it.
- [x] Leaving the app and returning, by its icon, its notification or a session starting, finds the
  same page open. Only an error's notification goes to the main screen, which shows it. [ReturnTest]

## Taskbar, navbar and status bar

- [x] Favourites come first in slot order. Open favourites appear once. New apps join the end,
  existing entries keep their places and the least recent drop off at capacity. Favourites leave a
  slot for the latest open app. [TaskbarTest]
- [x] An entry identifies the app to open. An existing task is raised. A launch less than 5 s old
  is left to start. [TaskbarTest], [OpeningTest]
- [x] The launcher stays out of the list of recent apps used by the taskbar. [DashTest]
- [x] Auto places the bar at the bottom in portrait and left in landscape. Bottom, Left,
  Right and Top stay fixed. Turning the bar off removes its strip. [HomeLayoutTest]
- [x] The bars float over home, the status bar over the dash too, and are flat over an app.
  [NavbarLookTest]
- [ ] **Device** Over an app the bars at the top and bottom show it blurred, and turn solid with
  battery saver on, which stops the blur. Check their text still reads at a glance over a light map.
  One at the side is always solid, as apps leave the space under it blank.
- [x] Apps run full screen, with system bar insets where the bars are. Before Android 14 the bars
  are drawn beside the display, and never hide. [AppInsetsTest], [NavbarTouchTest]
- [x] The status bar spans the top, above the navbar on any edge and above apps. Each bar has
  its size. [HomeLayoutTest], [DashTest]
- [x] Only one bar shows a module, spacers aside. Turning a bar off frees its modules. Turning
  the status bar back on drops the ones the navbar has. [BarModulesTest]
- [x] The battery follows the phone's as it changes. [BarStatusTest]
- [ ] **Device** Check signal and network follow the phone's as they change, and the temperature
  is fetched again every 15 minutes, or every 30 s until there is one.
- [ ] **Device** Check the status bar's black corners meet the screen's edges, and its text
  reads at a glance.
- [ ] **Device** Open a favourite by touch, switch tasks and check the blue ring follows the
  top app. With the navbar off, verify the taskbar is absent.
- [ ] **Device** Check the Button mode module lights the buttons that move the selection, tapping it
  changes mode, and it's gone for a device with no buttons or one mode.
- [ ] **Device** Check flat bars span the full edge.

## Immersive

- [x] An immersive app collapses the unrevealed bars, and the open dash brings the status bar
  back. [NavbarLookTest]
- [x] The status bar hides with the navbar and leaves no grip. A swipe from the navbar's grip or
  down from the top shows both. [NavbarTouchTest]
- [x] On each edge, a swipe may start up to 32 dp inward of the grip and must travel 40 dp
  inward. Short, outward and sideways motion fail. The reveal lasts 5 s from the last use.
  [HomeLayoutTest]
- [ ] **Device** Tap the centred grip and swipe from each edge. The app shows around the grip, and
  the bar must overlay it without resizing it.

## Home

- [x] A session on a differently shaped device lays home, the dash and the bars out afresh, over
  an app left open too. [DeviceChangeTest]
- [x] The launcher is excluded from the phone's recents. [HomeLayoutTest]
- [ ] **Phone and device** Check Auto uses the last connected device's orientation. Start a
  session with an app in front on the phone. It must stay there. Check recents after disconnect.

## Phone remote

- [x] Rows hold at most two modules. Navigation, the navbar and the switchgear each occupy a
  separate row.
  Spare height is shared around and between rows. [PhoneRemoteTest]
- [x] The navbar module is the device's navbar, with its modules in order, and works the device
  as that does. Its taskbar has every favourite and open app, scrolling where they don't fit. It
  shows with the device's navbar off too, but not in Android Auto. With the phone on its side
  it's upright, beside the other rows. [PhoneRemoteTest], [RemoteNavbarTest]
- [x] Whatever opens the dash from the remote opens it on the phone and leaves the device's as it
  is, open or not: the navbar's and system navigation's Dash buttons, and any button mapped to
  it. It's worked by touch, so it has no highlight or button hints. Apps and notifications chosen
  there open on the device. Back, the logo and disconnecting close it. [PhoneDashTest],
  [RemoteNavbarTest]
- [x] The switchgear module draws the connected device's buttons as its settings do, with what each
  does in the mode in use. They work as the device's do, held and pressed twice too, and touching
  a label presses its button. A press on the device lights its button. Without the height for
  labels, the buttons off the pad are a bare row. It doesn't show in Android Auto or for a device
  with only a touchscreen. [PhoneRemoteTest], [PhoneDashTest]
- [x] The grid rejects overlap. Switching from d-pad to controller buttons allocates distinct
  mappings or refuses the change when full. Text, icons and colours survive saving.
  [PhoneRemoteTest]
- [x] Disconnect in the app bar asks first and Cancel keeps the session. [RemoteScreenTest]
- [x] Dimming and automatic brightness default on. After 10 s untouched, the idle setting is
  33% of active brightness by default. Touch restores brightness and restarts the timer.
  [PhoneRemoteTest], [RemoteDimTest]
- [x] Unconnected home stays awake for 2 minutes after the last touch. A live session keeps
  it awake. [PhoneRemoteTest]
- [x] Loading, failure and a loaded value are distinct. A pending setup check shows as loading.
  Stale results cannot overwrite a newer request. [HomeStateTest], [LoadableTest], [RefreshedTest]
- [x] The dash, bars and a preview follow the apps on the device's display as they open, close
  and hide the bars. Closed with no app behind, the dash returns. [SeenWatchTest], [SeenTest]
- [x] A keyboard still up from the app before doesn't move or squeeze the remote. [RemoteScreenTest]
- [x] Updates report download progress, ignore duplicate requests and return to idle after
  failure or installation. [UpdatesInstallTest]
- [ ] **Phone and device** Check system navigation stops growing at its maximum size and
  its second button opens the dash on the phone. Check a round d-pad and a cross in button mode.
  Verify each mapped key produces one down and up on the virtual keyboard, including cancellation.
  Confirm Disconnect ends the session.
- [ ] **Phone** Delay updates and weather. Each shows progress until the result
  arrives. Check automatic dimming and touch recovery under changing ambient light.

## Devices and streaming

- [x] The waiting card offers every nearby disabled or unpaired device. Disabled devices have
  distinct notification identities and connect actions. [NearbyDevicesTest], [DeviceNoticeTest]
- [x] Slipstream scans only while its screen is open. [ListeningServiceTest]
- [x] A scan only asks for services of nearby devices that could be a CarPlay device, by class and
  name. Phones, computers, toys and nameless unclassified devices are left alone. [ServiceProbeTest]
- [x] Block wireless Android Auto is off by default. With it on, Android Auto can't use Bluetooth while
  Slipstream listens in Slipstream mode, linked or not, even after Android resets its permissions. It
  can again as soon as Slipstream is disabled, or a minute after it dies or is uninstalled.
  [BlockAndroidAutoTest]
- [x] Where Android denies the shell MANAGE_APP_OPS_MODES, Android Auto is disabled as an app instead,
  so it doesn't work over USB either until unblocked. The setting says so. Android Auto that someone
  else disabled stays disabled. [AndroidAutoBlockTest], [ShellBlockTest]
- [x] Where Android refuses both, home warns that wireless Android Auto can't be blocked and still
  says Ready to connect. Turning the setting off hides it. [AndroidAutoBlockTest], [HomeStateTest]
- [ ] **ColorOS phone** With permission monitoring on, Android Auto is disabled while Slipstream
  listens, or the warning shows. With Disable permission monitoring on, only its Bluetooth is blocked.
- [ ] **Android Auto unblocked** Android Auto can use Bluetooth again once the switch is off or the
  profile is in Android Auto mode.
- [ ] **Android Auto allowed** With the block off, or refused by the phone, a linked disabled device that takes Android Auto is
  left to it, and Slipstream pauses.
- [x] A paused device stays eligible until its hold expires. Projection renews the hold and
  the stored hold survives an app restart. [HoldTest], [HoldStoreTest]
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
  has it. A placeholder counts as not having it. [MacLookupTest]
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
- [x] Every 5 s a session logs frame rates, touches lost or slow, task checks, heat and free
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
- [ ] **Two devices** Check each nearby device has its own button and each disabled device
  has a separate notification. Act on one and check the other stays available.
- [ ] **Phone and device** Connect, verify live video and input, disconnect and reconnect.
  Check the session display turns off between connections. Repeat after a phone reboot.

[AndroidAutoBlockTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/AndroidAutoBlockTest.kt
[ShellAudioTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ShellAudioTest.kt
[ShellBlockTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ShellBlockTest.kt
[BlockAndroidAutoTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/BlockAndroidAutoTest.kt
[BarModulesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/BarModulesTest.kt
[BarStatusTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/BarStatusTest.kt
[FrameRateTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/FrameRateTest.kt
[NavbarTouchTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/NavbarTouchTest.kt
[ServiceProbeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ServiceProbeTest.kt
[ServerStatsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ServerStatsTest.kt
[StreamStatsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/StreamStatsTest.kt
[DeviceChangeTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/DeviceChangeTest.kt
[SwitchgearTypeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SwitchgearTypeTest.kt
[IllustrationTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/IllustrationTest.kt
[NotificationGroupTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NotificationGroupTest.kt
[MappingsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/MappingsTest.kt
[DashNavigationTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/DashNavigationTest.kt
[DashTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/DashTest.kt
[OpeningTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/OpeningTest.kt
[AppInsetsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/AppInsetsTest.kt
[EncoderTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/EncoderTest.kt
[ErrorCardTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ErrorCardTest.kt
[ListeningServiceTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/ListeningServiceTest.kt
[IapChannelTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/IapChannelTest.kt
[ListeningTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ListeningTest.kt
[HoldStoreTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HoldStoreTest.kt
[HoldTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HoldTest.kt
[HomeLayoutTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HomeLayoutTest.kt
[HomeStateTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HomeStateTest.kt
[AaPictureTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/aa/AaPictureTest.kt
[LoadableTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/LoadableTest.kt
[MediaPlaybackTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/MediaPlaybackTest.kt
[MacLookupTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/MacLookupTest.kt
[NavbarLookTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NavbarLookTest.kt
[NearbyDevicesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NearbyDevicesTest.kt
[NoticeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NoticeTest.kt
[PairingTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PairingTest.kt
[PhoneDashTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/PhoneDashTest.kt
[PhoneRemoteTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PhoneRemoteTest.kt
[AccessoryWifiTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/AccessoryWifiTest.kt
[SavedWifiTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SavedWifiTest.kt
[PrimaryJoinTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PrimaryJoinTest.kt
[PressesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PressesTest.kt
[QuickSettingsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/QuickSettingsTest.kt
[RefreshedTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/RefreshedTest.kt
[RemoteDimTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/RemoteDimTest.kt
[PhoneAddressTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PhoneAddressTest.kt
[RemoteNavbarTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/RemoteNavbarTest.kt
[RemoteScreenTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/RemoteScreenTest.kt
[ServerTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/ServerTest.kt
[ReturnTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ReturnTest.kt
[SetupTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/SetupTest.kt
[SetupIssueTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SetupIssueTest.kt
[SetupWatchTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/SetupWatchTest.kt
[SeenTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SeenTest.kt
[SeenWatchTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/SeenWatchTest.kt
[TaskbarTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/TaskbarTest.kt
[DeviceNoticeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/DeviceNoticeTest.kt
[UpdatesInstallTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/UpdatesInstallTest.kt
[WirelessPairingTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/WirelessPairingTest.kt
