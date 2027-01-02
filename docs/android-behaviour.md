# Slipstream Android behaviour checklist

Checked items link to automated coverage. Open items are hands-on checks. Use a parked
bike for switchgear and device checks. Record the phone, Android version, device
and result when checking a release. Change the expectation here when a decision changes.

Run `just slipstream-unit-test` for the JVM checks and `API=33 just slipstream-emulator-test`
for both emulator suites. Use 33, 34, 35, 36 or 37.2. GitHub runs the JVM suite once and
both emulator suites on Android 13–17 before building a release. The emulator tests use
a disposable Google APIs image and reinstall Slipstream.

## Setup and reconnect

- [ ] **Phone** In light and dark mode, check Settings and the app picker have legible system bars,
  blue controls and a clear selected state. The remote stays dark.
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
- [x] Ready to connect has a list of the devices under it, each once: those with Autoconnect, which have
  its icon, then those with it off, then new ones nearby. A tap connects, or pairs a new one.
  [DeviceRowTest], [DeviceRowsTest]
- [x] A known device's menu button opens a sheet with Autoconnect, Edit and Remove. [DeviceRowsTest]
- [ ] **Sheet** With gloves on, open a device's sheet, turn Autoconnect off and on, and tap Edit: its
  settings open, showing it on.
- [x] Connecting a device with Autoconnect off leaves it off. The device may connect until it's
  disconnected, fails to connect, or has been gone 30 s. [DevicesTest], [UntilGoneTest], [TurnTest]
- [ ] **Autoconnect off** Tap such a device: it connects, and comes back by itself after a brief dropout.
  Disconnect it, or switch it off for a minute and on again: it stays unconnected, with the nearby icon.
- [x] While one connects, a loading indicator and Cancel have the devices' place. Cancel brings them
  back, and holds the device off as Disconnect does. Pairing has no Cancel, as Android's dialog does.
  [HomeViewTest], [ConnectionFailureTest]
- [x] While connecting or pairing, the device's icon has the logo's place in its circle. [HomeViewTest]
- [ ] **Cancel** Tap a device that's on, then Cancel before it connects: it stays unconnected, and
  another tap connects it.
- [x] A failed connection is an error card above the devices, naming the device and why where that's
  known, with Retry and Report issue. It goes once dismissed, after a minute, or once another attempt
  starts. [HomeViewTest], [ConnectionFailureTest]
- [x] The error card for one failed attempt is the colour of other cards, with a red icon and a button to
  dismiss it. One for what lasts until it's fixed is red, with no such button. Lasting ones are Slipstream
  not listening, a connection blocked by setup, the wait after repeated failures, and a page that
  couldn't load. [HomeStateTest], [HomeViewTest], [ErrorCardTest], [ConnectionFailureTest]
- [ ] **Refused** Connect a device that refuses CarPlay, then dismiss the error: the devices are still
  listed, and it isn't tried again until it's tapped.
- [x] A known device has the nearby icon, and a brighter badge, while it has a Bluetooth link and for a
  minute after a scan finds it. The rows keep their order. [DeviceRowTest], [DeviceRowsTest], [SightingsTest]
- [ ] **Device** With a device on but not connecting, tap it: it connects. With it off, the
  error card says No answer after 15 s.
- [x] Removing a device, from home or its page's top bar, asks first, then forgets its settings and leaves
  the other devices'. [DevicesTest], [DeviceRowsTest], [RemoveDeviceTest]
- [ ] **Remove** Remove a device from home, and another from its settings: it's gone from Android's paired devices and from
  Slipstream's, and home offers to pair it again while it's discoverable. Remove one in a session, and
  the session ends first.
- [x] The notification names the known devices, or says which was disconnected by hand. Expanded,
  it lists them one under another. Disable is the only button, and a tap opens home, where they
  connect. It uses only Android's layouts: after a reinstall the notification shade can lack the app's,
  and Android ends an app whose foreground notification can't be drawn. [HomeStateTest], [NoticeTest], [HintNotificationTest]
- [x] During a stream the notification is titled with the device's name, over the active app's name, or
  Dashboard with the dash open. The device's icon is on the right. [NoticeTest], [LiveUpdateTest]
- [x] On Android 16 and later the connection notification requests Live Update promotion while
  streaming. Active ride uses default importance without sound or vibration so it can appear on lock
  screens that hide silent notifications. Disconnecting restores the low-importance Connection channel.
  [HintNotificationTest], [LiveUpdateTest]
- [ ] **Live Update** With Live Updates allowed, connect a device. Check for promotion in the
  notification shade and a status bar chip. Lock the phone with silent notifications hidden and check
  the ride is visible. Disconnect and check the ordinary notification returns.
- [x] Setup is checked as Bluetooth, permissions, developer settings, the network, the server or
  Android Auto change. With nothing to set up there are no other checks; a fix Android doesn't
  announce is looked for every few seconds while it's needed. [SetupWatchTest], [SetupIssueTest]
- [x] Where Android Auto has no settings to open, as when it's disabled, the phone's open instead.
  [SetupActionsTest]
- [x] The factory's Android Auto stub counts as not installed. A disabled Android Auto doesn't. [AndroidAutoTest]
- [ ] **No Android Auto** On a phone with only the stub, pick Android Auto in a profile. The mode stays on
  Slipstream, and a dialog offers to install it. The Quick Settings tile does the same. A profile already in Android Auto mode has Android Auto not installed on home, and its preview opens the dialog.
- [x] Failing to start, stopping by itself or failing to register with Bluetooth for 10 s is an
  error, not a setup issue: a card on home with the reason, Retry and Report issue, an alerting
  notification, and Error on the tile. [ListeningTest], [ErrorCardTest],
  [HomeStateTest]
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

## Dash

- [x] Home is the dash on the wallpaper, blurred, where it can't be closed. An app left on the display
  carries on in the next session. [DashTest], [DashNavigationTest]
- [x] An app chosen in the dash or taskbar opens over home, and any app before it goes under. So as it
  closes the dash is there, on Shortcuts, not the app before. [DashTest]
- [x] On home a button works the dash even while an app just chosen is on its way, or the display is
  still opening. [DashTest]
- [x] Where Android ended that app between the sessions, the dash is open over it, as it may come
  back blank. [DeviceChangeTest]
- [x] Where a crash took home off the display, the next session starts it again. [DeviceChangeTest]
- [x] It fills the display but for the status bar. Over an app the navbar fades out under it and is back
  as it closes. There's no navbar on home. [NavbarLookTest], [DashTest]
- [x] On landscape screens the menu bar runs down the left side, or down the right if the navbar
  is there. Its background reaches the display's edges. [HomeLayoutTest], [SchemesTest], [DashTabsTest]
- [ ] **Device** Check the Zephyr blue dash and bars in both themes, flat with no gradients.
  Button navigation highlights the active menu in silver or slate.
- [x] On portrait screens, a default scheme that steps through menus, as in Navigation, puts the bar down
  the side. One that changes menus with left and right, as in D-pad, puts it along the
  bottom, or the top with the navbar there. Without a scheme, the bar follows the navbar's
  edge, or the bottom when it is off. The phone's dash uses the left in landscape and the bottom
  in portrait. [SchemesTest]
- [x] Vertical tabs put their labels under the icons when the status bar and Close leave room.
  Shorter rails in landscape label only the menu shown, its icon moving up as the label opens. Horizontal tabs put labels beside the icons on expanded
  widths and underneath otherwise. [DashTabsTest]
- [ ] **Device** On portrait, with a scheme that only moves up and down, the bar down the side has icons alone. The
  large list in the middle has the labels.
- [x] Until its type is chosen, a device with up and down but not left and right is taken for a
  dial, unless its maker's pad fits. [SwitchgearTypeTest]
- [x] Pressing a dial with no Back or Home button twice opens the dash. A dial comes with only Navigation, as it can't go left or right. [SchemesTest]
- [x] Its menus are Shortcuts, Apps, Notifications, Media and Settings. It always opens on Shortcuts. The next menu after the last closes it over an app, else
  they go round. [DashNavigationTest], [DashTest]
- [x] Over the foot of the dash, or under the menu bar where that's along the top, is how to move, select, go back and change
  menu, a double press as "× 2", without Back where a button has it printed on. Items fade out under it. With the menus in the
  middle of the screen it's a column to their right, or not there where the screen's too narrow. It shows each time the dash opens, goes at a
  press or touch, and is back after 10 s without one. The Switchgear page goes without, as its drawing fills the foot.
  [SchemesTest], [DashTabsTest], [ModesPageTest]
- [x] Until three things have been chosen by button on a device, each app that comes up with a mode of its own shows how to
  open the dash, but not once the dash is touched or opened from the navbar, until a button next works it. [SchemesTest], [DashTest]
- [x] The rest of what each button does in an app is on its Switchgear page. What opens the dash is Open/hide dash, or Open dash/back where it goes back. [SchemesTest]
- [x] Its buttons follow the device's default scheme, whatever app it's over and whatever that app uses. What
  opens it closes it, from anywhere in it, and never changes menu.
  With the menu bar down the side, left goes back to it and right or the middle goes in, whatever the scheme;
  left's tip is Menu where it's Left in apps, else Back. With the bar along the top or bottom, left and right change menu and the middle selects.
  On a dial with no Back button, what opens it is Back in it. [SchemesTest], [DashTest], [PhoneDashTest]
- [x] It opens in the first menu's items, but on a portrait screen with the bar down the side it opens in the menu bar. [DashTest], [PhoneDashTest]
- [x] With the bar along the top or bottom Back closes it over an app, from a settings page
  once out of it. The buttons are never in the menu bar. [DashNavigationTest], [DashTest]
- [x] With the bar down the side, or on a dial, the menu bar is the only place to change menu. There up and down change menu, going round, and select goes into one with
  items. Back goes from the items to the menu bar, and from there closes the dash over an app.
  [DashNavigationTest], [SchemesTest], [DashTest]
- [ ] **Device** While the buttons are in the menu bar, it's a large list in the middle of the screen,
  with no items. As select goes into a menu it moves back to its edge and the items come up. Back is
  the reverse. By touch and on the phone it stays at its edge.
- [x] Up and down go through the menu's list, and wrap. Held, they repeat, faster after a second.
  [DashNavigationTest], [DashTest]
- [x] Shortcuts starts on the last app used of those listed but the one in front, else the first
  other, so opening the dash then selecting swaps apps. [DashNavigationTest], [DashTest]
- [x] An app's icon looks the same at any size, its margins too. [DrawableFitTest]
- [x] Beside the shortcuts is how the highlighted app last looked on the display, in an earlier session too, else in the phone's
  recents, or its icon where it's in neither or forbids screenshots. The look is kept, in the app's private files, as the dash opens over
  an app, another app replaces it or the session ends, for favourites and recent apps. [DashTest]
- [ ] **Device** With no favourites or recent apps, Shortcuts says they show there, under a star in a cookie shape.
- [x] The highlight follows its item as lists change. [DashNavigationTest]
- [x] Media is a player: up is the previous track, select plays or pauses and down is the next
  track, with no highlight. It's for whatever is playing, else the first player with a track. With
  nothing playing, play asks Android for the last player. [DashNavigationTest], [DashListenerTest]
- [x] Notifications are grouped as on the phone, each conversation on its own. One saying a single
  thing opens on the device; others expand to their messages, Open, and Mark as read or Dismiss.
  Clear all dismisses them all. A group's summary goes with the last of it.
  [NotificationGroupTest], [DashListenerTest]
- [x] Settings has the app in front's settings under its name and icon, Switchgear, on a device with buttons, and Scale.
  Under System are Theme and Sound, then a red Disconnect button at the bottom. With no app in front its settings aren't
  there; the defaults they start from are changed on the phone. Each has a page under a title bar with Back, an app's named in it, e.g.
  "Switchgear - Maps", and all but Disconnect show what's in use, by name and a symbol, Scale's a letter beside one at 1×.
  An app on the default says so, e.g. "Default - D-pad".
  Changes made in the phone's settings show at once. Select goes into one, starting on what's in use, and Back or choosing
  returns to its row. The navbar's Back does what the device's does: out of a page, to the menu bar where that's down the side,
  then closed.
  [DashNavigationTest], [DashTest], [PhoneDashTest]
- [x] An app's Switchgear page lists the modes, a circled tick on the one in use. Beside them, or under them in
  portrait, a drawing shows what every button does in the highlighted one, or by touch the one in use. [ModesPageTest]
- [x] Choosing a mode goes back to the app and names both, e.g. "Maps - D-pad". It changes nothing in the dash or
  other apps. [DashNavigationTest], [DashTest]
- [x] Changing the default scheme on the phone changes it in apps that follow it, without naming one on the device.
  [SchemesTest]
- [x] Theme is Light, Dark or System, kept per profile, and is also in the profile's Slipstream UI
  settings on the phone, which change it during a session too. Android has no theme per display, so it's the
  phone's too until the session ends, when the phone gets its setting back, schedules included,
  unless it was changed on the phone meanwhile. The dash, home and bars follow it, and the phone
  remote stays dark. [QuickSettingsTest], [DashTest], [PhoneDashTest]
- [x] Scale is the app in front's on the device, from 0.25× to 3×, on an upright bar with the default's under it: up is
  larger and down smaller, in steps of 0.25, until select or Back. By touch, the bar or its buttons move it. The app changes
  under the dash 1.5 s after the last step. Back at the default's scale, it follows the default again.
  [QuickSettingsTest], [DashNavigationTest], [DashTest], [PhoneDashTest]
- [x] Sound is the device, by name, or Phone, the same setting as in the device's settings on the phone.
  It's not there for a device that can't play sound. [DashTest]
- [x] Disconnect asks first. [DashTest]
- [ ] **Device** Check each theme's swatch is in its colours, System's half in each, and the scale's
  bar springs to each step. Disconnect from the dash.
- [ ] **Device** Resume a real player once Android has dropped it.
- [ ] **Device** With the navbar on each edge and off, check that over an app the taskbar's icons fly to
  their rows, the navbar grows into the menu bar, and the app shows through, blurred. Rows, and the menus, grow from
  80%, a little past full size and back, and fade in where they are, each 0.07 s after the one above. The tips
  spring up the same way as it opens, in from the right beside the menus in the middle, and go one by one, the last first, at a press.
  Closing is the same in reverse, a little slower, the rows going together, with no icon seen twice or missing. As an app closes, the dash is already under it. The highlight,
  menus and rows spring as they move. A menu's items are in the middle, scrolling where they don't
  fit. Touch a menu, an item, outside them and the lit logo,
  which shows only over an app. In the navbar and the menu bar the logo is three silver waves on the
  app icon's blue, with a silver outline. Working an app by button puts no background on the navbar's Back.

## Switchgear

- [x] A device's type of switchgear, with the buttons it has and how they're drawn, comes from its
  model, else from the buttons it declares, a stick being four arrows. Where those fit several, the
  likeliest is used, and the settings ask which it is. The user's choice wins while it fits.
  [SwitchgearTypeTest], [SchemesTest]
- [x] In the drawing, each label's line starts on its button, and a tap picks the button under it, else
  the nearest. Buttons off the pad are drawn as keys under it, in pairs, with the track keys together.
  An arrow the device can't send is faint, with no label. [IllustrationTest]
- [x] The CFMoto starts as a D-pad: arrows are arrows, the middle selects, pressed twice goes back,
  and held for 0.6 s opens the dash. In Navigation up and down step, left is
  Back, right and the middle select, and holding the middle opens the dash too. [SchemesTest], [PressesTest]
- [x] What opens the dash is the device's, the same from every app and scheme: holding the middle, or pressing it
  twice on a dial with no Back or Home button. Choosing Open dash on another press moves it there, in every app. Only
  presses the dash doesn't need to be worked offer it. A Home button always opens it as well.
  [SchemesTest], [SwitchgearTypeTest], [SwitchgearSettingsTest]
- [x] No scheme can use what opens the dash. In D-pad and Navigation the action there moves to another press of the
  same button, a hold before a double press. In a custom scheme it's hidden, and comes back if Open dash moves. [SchemesTest]
- [ ] **Phone** In Switchgear settings, move Open dash and check the drawing follows, by default and in an app.
- [x] A button that also does something pressed twice waits 0.3 s for the second press, or until another
  button is pressed, so they act in the order pressed. [PressesTest]
- [x] An app's mode changes in the dash's Settings, under Switchgear, or with the bar's Switchgear scheme module,
  for the app in front, and for any app in the device's Switchgear settings. The default is for the dash and Android Auto,
  and apps until they're given another. They keep the last one used on each device, and coming to one with a mode of its own names it, but not to one on the default.
  A change is named, with its app, on the device and on the phone remote.
  [SchemesTest], [RemoteNavbarTest]
- [x] Scale in the device's Display settings has Default and each app given a scale, as its Switchgear settings have for buttons.
  Default's is previewed, and is for the dash, the bars and every other app. A change to it shows 1.5 s after the last step.
  Add app gives another app a scale, starting from the default's, and removing one goes back to it. In Android Auto mode
  there's only one scale. [AppOverridesTest], [AppScaleTest], [DisplaySettingsTest]
- [x] An app with its own scale has it on the device's display alone: the dash, the bars and other apps keep the default,
  and the app is back at the phone's when it's opened there. A change shows 1.5 s after the last step, without
  the display reopening. [AppScaleTest], [AppOverridesTest]
- [ ] **Device** Set a larger scale for an app in front. It redraws, and its bars and the dash stay as they were.
- [x] The device's Switchgear settings have its pad, if it could have another, then Default and each app given its own
  scheme. Picking one shows what its buttons do and its scheme: D-pad, Navigation, or Custom once a button is changed.
  Add app gives another app the default's to start with. Removing an app goes back to the default, asking first if it has
  a custom scheme. [SwitchgearSettingsTest], [SchemesTest]
- [x] Tapping a button opens a sheet with what each way to press it does, and tapping one of those a page of actions,
  in sections that start closed. Pressing one opens or closes it; closed, it names the action in use if that's in it.
  Choosing an action goes back to the drawing. Each scheme has its icon, as on the device. Changing a button makes that app's scheme, or the
  default's, Custom, starting from the one in use. The schemes keep their order, here and on the device, whichever is the default. The others leave Custom as it was, and changing a button in one
  asks before replacing it. Remove custom scheme asks first, then goes back to the built-in one it was made from, for an app
  too, whatever the default is. Where that isn't known, it's the switchgear's first: D-pad, or Navigation on a dial.
  [SwitchgearSettingsTest], [SchemesTest]
- [x] A custom scheme is one app's, or the default's, on one device. An app without its own follows the default's. Both are
  called Custom in the dash, the default's Default - Custom where the app has its own. [SchemesTest]
- [x] The schemes named in earlier releases are still there, shared by devices with the same type of switchgear, with Delete
  where one's in use. Changing a button leaves one as it was. The one chosen then is the default, and what opened the
  dash in it does so everywhere. [SchemesTest]
- [x] Buttons can also send media, volume, call, keyboard, function and controller
  keys, and app keys, which Android gives no meaning. In the dash, buttons off the pad keep the default scheme's
  media and volume keys. In Android Auto mode the phone takes the media and volume keys that Android
  Auto doesn't, and other keys it doesn't take do nothing. Volume keeps stepping while its button is
  held. [SchemesTest], [DashTest]
- [ ] **Device** Map the headset button, and answer and end a call. Bind an app key in an app with key
  settings.
- [x] Buttons for the next and previous track skip tracks, in the dash too, unless a mode maps
  them to something else. [SchemesTest]
- [x] Any button can be held, unless its type of switchgear reports it as a tap however long it's pressed, as
  the CFMoto does all but the middle, and a dial its turns. Those have no Hold when mapped. [SwitchgearTypeTest]
- [ ] **Device** With such a button on the phone remote's Switchgear module, holding it is one tap too.
- [x] A release follows the scheme its press had. [PressesTest]
- [x] Builds made with `just slipstream` have Developer settings, under General. There a device can be
  treated as having other switchgear, to try with the phone remote's Switchgear module. Other builds
  ignore it. [DeveloperTest]
- [ ] **Switchgear** On the bike, press and hold each button in both modes, in an app and in the
  dash. Check that no key stays down, the mode shows when it changes, and the settings
  drawing lights as buttons are pressed, and a dial's turns. Tap a button or its label to change it.
- [x] Leaving the app and returning, by its icon, its notification or a session starting, finds the
  same page open. Only an error's notification goes to the main screen, which shows it. [ReturnTest]

## Taskbar, navbar and status bar

- [x] Favourites come first in slot order, then recent apps, here and in Shortcuts. Open favourites appear once. New apps join the end,
  existing entries keep their places and the least recent drop off at capacity. Favourites leave a
  slot for the latest recent app. [TaskbarTest]
- [x] Recent apps are those open on the display, then the last used in this session or earlier ones, closed or not, up to 8.
  Uninstalled ones go. [DashNavigationTest], [DashTest]
- [x] A new install's favourites are the four apps used most on the phone over the last four weeks that can be opened, without its home app. They're
  picked once the shell server first runs, unless favourites have been set or an app used in a session.
  Once the user has changed them, to none too, they're left alone. [FirstFavouritesTest], [DashTest]
- [ ] **Phone** On a new install, finish setup and check Favourites has the apps used most.
- [x] An entry identifies the app to open. An existing task is raised. A launch less than 5 s old
  is left to start, until the app has come up: one closed can be opened again at once.
  [TaskbarTest], [OpeningTest], [DashTest]
- [x] An app's power saving screen on the phone, as Google Maps has while navigating on a Pixel 10, stays there: opening the
  app on the device brings the app itself. Android opens the app on the phone as that screen closes, and it goes
  straight back to the device, behind another app in front there. [MinModeTest]
- [ ] **Phone and device** Navigate with Maps on the device and turn the phone's screen off, for Maps' power saving screen,
  then off again. Maps is still on the device each time.
- [x] The launcher stays out of the list of recent apps used by the taskbar. [DashTest]
- [x] Auto places the bar at the bottom in portrait and left in landscape. Bottom, Left,
  Right and Top stay fixed. Turning the bar off removes its strip. [HomeLayoutTest]
- [x] The bars float over home, the status bar over the dash too, and are flat over an app.
  [NavbarLookTest]
- [ ] **Device** The dash's button is the app icon. As the dash
  opens over an app it flies to the menu bar, and back as it closes.
- [x] The Switchgear scheme module's icon is the one the mode in use has everywhere, the dash's Settings too: left
  and right arrows for one that moves each way, as D-pad, back and enter arrows for one that steps through items, as
  Navigation, or sliders for a custom scheme. It's also where a change of mode is named. [SchemesTest]
- [x] The navbar is 52dp deep at full size. Over an app, touches out to the screen's edge reach it.
  [NavbarTouchTest]
- [x] From Android 16 apps draw no scrim of their own under the navbar. [DashTest]
- [ ] **Device** Over a map the bars at the top and bottom show it blurred, and sharp behind a deeper
  tint with battery saver on, which stops the blur. Check their text still reads at a glance.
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
- [ ] **Device** Open a favourite by touch, switch tasks and check the ring, in the phone's
  accent colour, follows the top app. With the navbar off, verify the taskbar is absent.
- [ ] **Device** Check the Switchgear scheme module has the mode's icon, tapping it
  changes the mode of the app in front, and it's gone with none in front, or for a device with no buttons or one mode.
- [ ] **Device** Check flat bars span the full edge.

## Immersive

- [x] An immersive app collapses the unrevealed bars, and the open dash brings the status bar
  back. [NavbarLookTest]
- [x] The status bar hides with the navbar and leaves no grip. A swipe from the navbar's grip or
  down from the top shows both. [NavbarTouchTest]
- [x] On each edge, a swipe may start up to 32 dp inward of the grip and must travel 40 dp
  inward. Short, outward and sideways motion fail. The reveal lasts 5 s from the last use.
  [HomeLayoutTest]
- [x] The grip has a strip along the whole edge, and an immersive app stops short of it, resized
  once as it comes up. Revealed, the bars go over the app. It fills the display again
  when it shows the system bars, and the phone if it moves there. An app behind it stops, and closing it
  goes to home. [NavbarTouchTest], [AppOverridesTest]
- [ ] **Device** Over an immersive app, check the navbar grows out of its grip and back into it over about 0.3 s, as the status
  bar slides in from the top and back. With only the grip there, the dash closes into it, and no icons fly.
- [ ] **Device** Tap the centred grip and swipe from each edge. Check an immersive app's buttons along the
  grip's edge can all be pressed, and nothing of home shows behind the revealed bar or the dash.

## Home

- [x] A session on a differently shaped device lays home, the dash and the bars out afresh, over
  an app left open too. [DeviceChangeTest]
- [x] Android's Back leaves home open. [DashTest]
- [x] The launcher is excluded from the phone's recents. [HomeLayoutTest]
- [ ] **Phone and device** Check Auto uses the last connected device's orientation. Start a
  session with an app in front on the phone. It must stay there. Check recents after disconnect.

## Language

- [x] Slipstream is in English and Spanish. It follows the phone's language, or the one picked
  for it in Android's app settings. Every string is in both. [TranslationTest], [WordingTest]
- [x] Logs and reports stay in English. [WordingTest]
- [ ] **Phone and device** In Spanish, check the settings tabs, the dash, the switchgear's labels
  and the notification for cut-off or untranslated text.

## Phone remote

- [x] Rows hold at most two modules. The navbar and the switchgear each occupy a
  separate row.
  Spare height is shared around and between rows. [PhoneRemoteTest]
- [x] The navbar module is the device's navbar, with its modules in order, and works the device
  as that does. Its taskbar has every favourite and open app, scrolling where they don't fit. It
  shows with the device's navbar off too, but not in Android Auto. With the phone on its side
  it's upright, beside the other rows. Editing other modules keeps the taskbar's apps.
  [PhoneRemoteTest], [RemoteNavbarTest]
- [x] The navbar's Dash button opens the dash on the phone and leaves the
  device's as it is, open or not. It's worked by touch, so it has no highlight. Apps and notifications chosen
  there open on the device. Back, the logo and disconnecting close it. [PhoneDashTest],
  [RemoteNavbarTest]
- [x] The switchgear module draws the connected device's buttons as its settings do, with what each
  does in the mode in use. They work as the device's do, held and pressed twice too, opening and
  closing the dash on the device. Touching a label presses its button. The scheme labels toggle
  shows its selected state while the labels are visible. With labels hidden, the pad has 24 dp of
  padding and grows to at most 280 dp across. The other buttons stack beside it if there is room
  for the stack, or sit in a row below. A press on the device lights its button. Without the height
  for labels, the buttons off the pad are a bare row. The module doesn't show in Android Auto or
  for a device with only a touchscreen. Whether labels show is kept in the profile. [PhoneRemoteTest], [PhoneDashTest]
- [ ] **Phone** The app bar starts with the device's icon, which home's logo turns into. Its buttons are the device's
  settings, a screen whatever the device, the profile, swatches as in Settings, and Disconnect.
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
- [ ] **Phone and device** Check the navbar's Dash button opens the dash on the phone.
  Check a round d-pad and a cross in button mode.
  Verify each mapped key produces one down and up on the virtual keyboard, including cancellation.
  Confirm Disconnect ends the session.
- [ ] **Phone** Delay updates and weather. Each shows progress until the result
  arrives. Check automatic dimming and touch recovery under changing ambient light.

## Devices and streaming

- [x] Home offers every nearby unpaired device, and any with Autoconnect off. The latter have distinct
  notification identities and connect actions. [DeviceRowTest], [NearbyDevicesTest], [DeviceNoticeTest]
- [x] Slipstream scans only while its screen is open. [ListeningServiceTest]
- [x] A scan only asks for services of nearby devices that could be a CarPlay device, by class and
  name. Phones, computers, toys and nameless unclassified devices are left alone. [ServiceProbeTest]
- [x] A device with Autoconnect, or connected by hand, is Slipstream's; others are left to Android Auto.
  While one of Slipstream's takes Android Auto, or lists too little to tell, Android Auto can't use Bluetooth while Slipstream
  listens in Slipstream mode, as it takes a device the moment it links. That holds after Android
  resets its permissions, and ends as soon as Slipstream is disabled, or a minute after it dies or is
  uninstalled. With no such device Android Auto isn't touched. [TurnTest], [BlockAndroidAutoTest]
- [x] Supports Android Auto, on each device's page, shows what was detected, or that nothing has been
  yet. Setting it replaces that, and detection never changes it back. Off, a device with Autoconnect
  doesn't need the block, and one without isn't left to Android Auto. [DeviceAndroidAutoTest], [TurnTest]
- [x] A paired device's name in Android's Bluetooth settings follows the one it's given here, once
  Bluetooth and the server are up. Clearing it puts the device's own name back, and a device paired
  again is named again. A name changed in Android's settings stays until this one changes. [BluetoothNamesTest]
- [ ] **Device** Naming a device renames it in Android's Bluetooth settings, and clearing the name
  puts its own back.
- [x] Autoconnect is unset until the user turns it on or off: its switch shows off, CarPlay stays
  up for the device and connecting it is offered. [DeviceAndroidAutoTest], [TurnTest]
- [x] It's another device's turn once one links without Autoconnect that takes Android Auto, or that may
  where the user turned it off. A device with Autoconnect or one being paired comes first, a session isn't interrupted, and
  an intercom changes nothing. [TurnTest]
- [ ] **Left to Android Auto** With one device on Autoconnect, link one without that takes Android Auto. The
  block lifts, Android Auto restarts and projects to it within about 20 s, and home says so. With Android
  Auto running over USB, it isn't restarted. The block returns a minute after the device has gone.
- [ ] **Use Slipstream** On a device left to Android Auto, it ends Android Auto's session and connects,
  leaving Autoconnect off. A device without CarPlay doesn't offer it.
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
- [x] Where Android refuses both, home warns that wireless Android Auto can't be blocked, while a
  device with Autoconnect may take it, and still says Ready to connect. [AndroidAutoBlockTest], [HomeStateTest]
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
- [x] Each device's settings choose where the phone's sound goes, the device unless changed, and it's
  kept. Where the device can't play it, Phone shows as picked and Device can't be, once it has
  connected. [SoundOutputTest]
- [ ] **Sound on the phone** With music on the device, set its Sound to Phone. About a second later the
  music plays on from the phone, or its headset, at the phone's volume, and the device's radio is back.
  Set it to Device, and the music moves back. Reconnect with Phone set: nothing plays on the device, and
  disconnecting doesn't pause the music.
- [ ] **Two devices** Check each nearby device has its own button and each one without Autoconnect
  has a separate notification. Act on one and check the other stays available.
- [ ] **Phone and device** Connect, verify live video and input, disconnect and reconnect.
  Check the session display turns off between connections. Repeat after a phone reboot.

[HintNotificationTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HintNotificationTest.kt
[AndroidAutoBlockTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/AndroidAutoBlockTest.kt
[ShellAudioTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ShellAudioTest.kt
[SoundOutputTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/SoundOutputTest.kt
[ShellBlockTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ShellBlockTest.kt
[BlockAndroidAutoTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/BlockAndroidAutoTest.kt
[BarModulesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/BarModulesTest.kt
[BarStatusTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/BarStatusTest.kt
[FirstFavouritesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/FirstFavouritesTest.kt
[FrameRateTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/FrameRateTest.kt
[NavbarTouchTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/NavbarTouchTest.kt
[ServiceProbeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ServiceProbeTest.kt
[ServerStatsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ServerStatsTest.kt
[StreamStatsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/StreamStatsTest.kt
[ConnectionFailureTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/ConnectionFailureTest.kt
[DashTabsTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/DashTabsTest.kt
[DeviceChangeTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/DeviceChangeTest.kt
[DeveloperTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/DeveloperTest.kt
[SwitchgearTypeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SwitchgearTypeTest.kt
[IllustrationTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/IllustrationTest.kt
[NotificationGroupTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/NotificationGroupTest.kt
[SchemesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SchemesTest.kt
[MinModeTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/MinModeTest.kt
[ModesPageTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ModesPageTest.kt
[DashNavigationTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/DashNavigationTest.kt
[DashTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/DashTest.kt
[DashListenerTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/DashListenerTest.kt
[OpeningTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/OpeningTest.kt
[AppOverridesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/AppOverridesTest.kt
[DrawableFitTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/DrawableFitTest.kt
[DisplaySettingsTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/DisplaySettingsTest.kt
[SwitchgearSettingsTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/SwitchgearSettingsTest.kt
[AppScaleTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/AppScaleTest.kt
[AppInsetsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/AppInsetsTest.kt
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
[HomeLayoutTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HomeLayoutTest.kt
[HomeViewTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/HomeViewTest.kt
[DeviceRowTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/DeviceRowTest.kt
[DeviceRowsTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/DeviceRowsTest.kt
[DevicesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/DevicesTest.kt
[RemoveDeviceTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/RemoveDeviceTest.kt
[UntilGoneTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/UntilGoneTest.kt
[SightingsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SightingsTest.kt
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
[BluetoothNamesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/BluetoothNamesTest.kt
[PressesTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PressesTest.kt
[QuickSettingsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/QuickSettingsTest.kt
[RefreshedTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/RefreshedTest.kt
[RemoteDimTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/RemoteDimTest.kt
[PhoneAddressTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/PhoneAddressTest.kt
[RemoteNavbarTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/RemoteNavbarTest.kt
[RemoteScreenTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/RemoteScreenTest.kt
[ServerWifiTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/ServerWifiTest.kt
[ServerTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/ServerTest.kt
[ReturnTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/ReturnTest.kt
[SetupTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/SetupTest.kt
[SettingsGrantTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SettingsGrantTest.kt
[AndroidAutoTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/AndroidAutoTest.kt
[SetupActionsTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SetupActionsTest.kt
[SetupIssueTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SetupIssueTest.kt
[SetupWatchTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/SetupWatchTest.kt
[SeenTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/SeenTest.kt
[SeenWatchTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/SeenWatchTest.kt
[TaskbarTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/TaskbarTest.kt
[DeviceNoticeTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/DeviceNoticeTest.kt
[UpdatesInstallTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/UpdatesInstallTest.kt
[UpdatesListTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/UpdatesListTest.kt
[VersionsScreenTest]: ../slipstream-android/app/android-test/io/github/cfraz89/slipstream/VersionsScreenTest.kt
[OlderBuildTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/OlderBuildTest.kt
[TranslationTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/TranslationTest.kt
[WordingTest]: ../slipstream-android/app/unit-test/io/github/cfraz89/slipstream/WordingTest.kt
[WirelessPairingTest]: ../slipstream-android/app/scenarios/io/github/cfraz89/slipstream/scenarios/WirelessPairingTest.kt
