# Slipstream Android: intended behaviour

What the app should do, as decided with the maintainer. Tests pin these; when a decision changes,
change it here first. Each item names the test that covers it, if any.

## D-pad and focus on home
- Arrows move to the nearest pane or navbar item in that direction, preferring ones in line.
  Next and Previous step a fixed order: panes, then the navbar end to end. *HomeNavigationTest*
- The first arrow with nothing focused highlights the first target. *HomeNavigationTest*
- From a pane into the navbar lands on the first taskbar entry, or Apps if there are none.
  *HomeNavigationTest*
- Select or a touch enters a pane; touching the navbar or the gaps changes nothing.
  *HomeNavigationTest*
- An entered app pane gets the keys; every other app is blocked from taking them. An entered
  widget pane hands the keys to home and focus stays inside it.
- Home leaves any entered pane. Back leaves a widget pane; inside an app pane it goes to the app.
  *HomeNavigationTest*
- Back with nothing entered clears the highlight. *HomeNavigationTest*
- A fullscreen app or the open drawer gets the d-pad, and the highlight clears.
  *HomeNavigationTest*
- A highlighted pane has an outline and a light wash. An entered pane keeps the outline; the
  other panes darken and the navbar fades. Taskbar icons get circular rings.

## Long-press middle
On the switchgear and on the phone remote's d-pad centre.
- Held about 0.6 s, focus moves to the navbar: Home, or Apps when already home. *PressesTest,
  HomeKeysTest*
- Arrows pass through as held, so they repeat. *PressesTest*
- Left goes to Back, right along the taskbar. On home, up goes into the panes.
- Select acts on the button. Back returns to where focus was, entered pane included.
  *HomeNavigationTest*
- Long-press again, or 8 s without a key, leaves without acting.
- It works over the open drawer too, so Apps closes it. *HomeNavigationTest*
- A key's release goes where its press went: claimed by home, or to the app. *HomeNavigationTest,
  HomeKeysTest*
- A collapsed immersive navbar shows while it has focus.
- A tap on the remote's centre sends select on release.

## Taskbar and navbar
- Favourites first, in slot order, then other open apps. An open favourite isn't listed twice.
- New apps go on the end; the least recently used drop off when full. Slipstream's launcher is
  never listed.
- The app on top has a blue ring.
- Favourites, open apps, their order and capacity. *TaskbarTest*
- Tapping an entry brings its app forward, or starts it. Tapping a docked app makes it fullscreen.
  *DockTest*
- On home the Home button becomes Apps. Apps again, or Home, closes the drawer. *HomeKeysTest*
- Home already on the head unit is raised, not relaunched, and still closes the drawer.
  *HomeKeysTest*
- The drawer opens over the current app.
- Opening an app that already has a task on the head unit raises it rather than relaunching; one
  launched in the last 5 s is left to start. *DockingTest, DockTest*
- Edge: Auto, Bottom, Left, Right, Top. Auto is bottom on portrait screens, left on landscape.
- Navbar off means no taskbar.
- Over a fullscreen app the bar is solid and edge to edge; on home it has the dock look.
- A top or bottom bar floats over non-immersive apps; with a side bar, apps sit beside a solid bar.

## Immersive
- An immersive fullscreen app, with "Ignore immersive" off, collapses the navbar to a grip in the
  middle of its edge.
- Tapping the grip, or swiping in from its edge, shows the bar over the app for about 5 s without
  resizing the app. The swipe starts within 32 dp of the grip and travels 40 dp inward.
- With "Ignore immersive" on, apps stay clear of the bar and it never hides.

## Home layout and docks
- Split ratio steps: 0, ¼, ⅓, ½, ⅔, ¾, 1. Orientation Auto (from the last connected unit),
  Horizontal or Vertical.
- A single app tile shows fullscreen.
- A docked app opens in its pane, and reopens there after Back. *DockingTest, DockTest*
- A session never moves the phone's current app onto the head unit.
- The launcher never appears in the phone's recents.

## Phone remote
- Modules sit in rows of at most two, equally spaced, outer edges included.
- System navigation has its own row and a maximum size. Home becomes Apps when the head unit is
  home.
- The remote module is a grid of d-pads and buttons. A d-pad in d-pad mode is round; in button mode
  it's a cross sending controller buttons. Each button has a unique mapping, a text or icon label,
  and a colour. Every key goes through the virtual keyboard as a down and an up.
- Favourites: Apps first, opening the phone's drawer. Only as tall as needed; pages when full.
- Disconnect is in the app bar and asks first.
- Dimming, on by default: after 10 s untouched, the screen drops to the idle brightness, 33% of
  the active auto level by default. A touch restores it. *RemoteDimTest*
- Unconnected, home keeps the screen awake for 2 minutes.
- A check still in progress shows as loading, never as off or none: setup issues, updates,
  weather, the app drawer. *HomeStateTest, LoadableTest, SetupTest*

## Head units
- The card lists every disabled and unpaired unit nearby, each with its own button. Each disabled
  unit gets its own notification. *NearbyUnitsTest, UnitNoticeTest*
