# Android Settings parity

Reference: `../sill/iOSClient/HostSettingsPanel.swift`, read on 2026-12-07, plus
`../sill/docs/settings-pane-plan.md`, `../sill/docs/full-screen-plan.md` and
`../sill/docs/steps/2026-11-12-full-screen.md`. The current Swift source uses a
whole-page pane, with an inset group for Quality / Resolution / Frame Rate;
it supersedes the older floating sheet. Android follows that structure using
Material 3 controls and Sill's existing colours. “Android today” below records
Android before this change. Conditional rows remain conditional.

| iOS row | Android today | Action |
| --- | --- | --- |
| Mac name; Done | Mac name; Done in floating panel | match — full-page pane; Done returns to stream |
| Stream size, frame rate, bitrate, connection, round trip | Same readout | match — retain Android's route information |
| On the virtual display | Not in readout | add |
| Locked Mac / off-console status | Same status | match — retain warnings |
| Home / away quality status, link recommendation and action | Same status and recommendation | match — retain action and Mac name |
| Hardware encoder warning | Same warning | match |
| Settings problem / loading / update message | Update message; other failures use existing notices | match — keep error handling; show loading words |
| Quality (current name; preset menu includes Mbps; custom bitrate shown) | Seven radio buttons and custom bitrate text | match — one dropdown row; preserve pending indication and custom value |
| Resolution — Retina / Standard | Two radio buttons | match — SingleChoiceSegmentedButtonRow |
| Frame Rate — 60 fps / 120 fps | Two radio buttons | match — SingleChoiceSegmentedButtonRow |
| Quality / rate / away explanation | Short fast-link warning | match — per-60-fps explanation, USB / Wi-Fi wording, screen-rate note; existing away status retained |
| Full Screen; explanatory note | Missing | add — after frame rate; under This device if Mac settings unavailable |
| Shake to Show Controls; explanatory note | Missing | add — default on, saved device preference |
| Prioritize Encoding Speed; explanation | Toggle without explanation | match — own group and iOS note |
| Virtual Display; availability warning or explanation | Toggle and availability warning | match — retain enabling rules, add normal explanation |
| Virtual Desktop; availability warning and explanation | Same conditional toggle and notes | match |
| Open Apps on the Virtual Desktop; explanation | Same conditional toggle and notes | match — retain paired-device and availability checks |
| Applies to every device / stream restart note | Missing | add — before Send Audio |
| Send Audio (Beta); update / audio / playback explanation | Toggle under Sound | match — after streaming settings, same beta wording and Mac name |
| Mute; this-device-only explanation | Under This device | match — directly below Send Audio, grouped together |
| Direct Wireless Connection; consequence / permission explanation | Before Sound; home-only permission note | match — after sound; retain “Only a paired device at home can change this.” and add normal explanation |
| SillHost persistence note | Changes last until SillHost quits | match — iOS wording |
| Away from home — Paired / reachability | Pairing managed on connection screen | iOS-only skip — Android has no equivalent live remote-access information row; do not infer availability from saved addresses |
| Pair This iPhone / iPad… | Pairing lives on connection screen | iOS-only skip — iOS pairing overlay has no connected-Android equivalent; preserve Android's connection flow |
| This iPhone / iPad heading | This phone / tablet | match — Android device terminology |
| Picture in Picture (where supported) | Missing | iOS-only skip — AVPictureInPicture-backed iOS workflow; Android has no background video / PiP lifecycle |
| Larger Picture (iPhone) and note | Phone-only toggle and note | match — retain Android's existing immediate layout behaviour |
| Hide Thumbnails While Typing (iPhone) | Missing | iOS-only skip — iPhone keyboard-lift layout; Android uses its existing keyboard-aware layout and Fit Window Above Keyboard |
| Share Clipboard | Same conditional toggle | match — grouped with paste controls |
| Paste on <Mac> Right Away | Same conditional toggle | match |
| Paste on <Mac>; system Paste control; inline clipboard note | Same conditional row, Android clipboard control and note | match — retain Android clipboard permissions and announcements |
| Hold, Then Drag | Android long press right-clicks | iOS-only skip — changing Android's established direct-touch long press is a separate input-behaviour change, not an inert Settings switch |
| Reverse Scrolling; explanation | Same toggle and explanation | match — use common iOS wording, retain Android mouse/trackpad distinction |
| Hold to Show Window Controls; stepper and note | Same stepper, no note | match — grouped and annotated |
| Three-Finger Gestures; explanation | Toggle and prose description | match — retain preference and host support checks |
| Swipe Up — Mission Control | Prose only | add — actionable row also usable with TalkBack |
| Swipe Down — App Exposé | Prose only | add — actionable row |
| Swipe Left or Right — Spaces | Prose only | add — separate actionable rows for each direction |
| Pinch — Apps | Prose only | add — actionable row |
| Spread — Show Desktop | Prose only | add — actionable row |
| Keys / Arrow Keys (iPhone only) | Tablet / keyboard-cover key rows already include arrows | iOS-only skip — iPhone's optional scrolling key-row layout is not Android's existing key-row layout |
| Take the Tour | Missing | iOS-only skip — tour content describes iOS layouts and gestures; Android has no tour to launch |
| What's New | Missing | iOS-only skip — iOS onboarding card has no Android counterpart |
| Sill version and build | Missing | add — Android BuildConfig version and build |
| Disconnect from <Mac> (last) | Disconnect | match — name the connected Mac; pinned bottom control |
| — | Decoder size / automatic Standard note | Android-only keep — hardware decoder limit |
| — | Show Keyboard in Text Fields and note | Android-only keep — device group, same behaviour |
| — | Fit Window Above Keyboard and note | Android-only keep — beside automatic keyboard setting |
| — | Show Stream Stats | Android-only keep — last device preference; hidden during Full Screen without changing preference |

## Full Screen implementation

Full Screen is session UI state, not a saved mode. Only the shake switch is
saved. The Activity retains the mode across a configuration recreation; leaving
the stream or reconnecting restores controls. Android's existing streaming
immersive policy remains in force, including transient system bars by system
swipe. Full Screen does not force a display mode, orientation, physical display
size or a DeX window to maximize: the picture uses the current window's bounds
minus its display cutout. Resizing therefore uses the same `VideoPanel` →
`setPanel` → debounced `sendViewport` path as rotation and normal layout.

The hidden layout omits bars, thumbnails, key rows, trackpad, clipboard chip,
HUD and notice overlays. Hardware keyboard input remains connected. The software
keyboard closes and is requested again on reveal if it was previously up.
Back and the picture's accessibility Show Controls action also reveal controls.

The Activity intercepts finger touches only while hidden, within 24 dp of the
physical left edge (or the left display cutout inset if larger). It buffers
original events until 8 dp travel establishes a rightward stroke no steeper than
45 degrees. A tap, other direction, second finger before recognition, or 300 ms
without recognition replays the original events to the stream. A claimed reveal
sends no pointer events. It finishes at min(window width / 3, 80 dp), or a
300 dp/s rightward flick after 12 dp, unless moving back at 200 dp/s. A cancelled
or short reveal leaves the viewport unchanged. Unlike iOS, there is currently
no interactive sliding preview or edge-pointer dwell. Shake uses the window's
foreground accelerometer listener, a 2.7 g threshold, a one-second cooldown,
and the saved switch; devices without an accelerometer still have edge swipe,
Back and accessibility reveal.

## Verification

- `git diff --check`: passed.
- Offline Kotlin 2.4.21 + Compose compiler compilation of all Android main Kotlin
  sources against cached AndroidX / Google dependencies and Android 37 SDK:
  passed (warnings only). A temporary BuildConfig provides the project's version
  constants. This is a source compilation check, not APK packaging / shrinking.
- Required `./gradlew assembleRelease --offline -q 2>&1 | tail -30`: blocked
  before project configuration by sandbox access to the shared Gradle lock file.
  Retried with a temporary writable Gradle home and `--no-daemon`; Gradle still
  cannot create its local FileLockContentionHandler socket:
  `java.net.SocketException: Operation not permitted`.
- Controller JVM checks with deterministic Android stand-ins: passed 13 edge
  gesture scenarios (pass-through, tap replay, distance/flick reveal, short,
  reversed, cancelled, vertical/left, timeout and multiple fingers), plus shake
  preference, cooldown and sensor lifecycle. These validate controller decisions
  and event delivery, not Android input dispatch or physical sensors.
- `testDebugUnitTest` was not run. No wrapper or local.properties edits made.
- ADB cannot start its socket listener in this sandbox. No live screenshots,
  device shake, keyboard restoration, Mac resize or DeX/freeform run is claimed.

Device acceptance still needed: enter Full Screen in phone portrait/landscape,
tablet and DeX; confirm all controls vanish, Mac window fits once, slow/fast edge
swipe reveals, short/reversed/cancelled swipes stay hidden, other edge touches
reach the Mac, shake respects the saved switch after relaunch, rotation/window
resize reports its actual viewport, and reveal restores the prior keyboard and
controls. The release build must also be run outside this restricted sandbox.
