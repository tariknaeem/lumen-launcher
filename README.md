# Lumen

Android launcher for the Galaxy Z Fold 8 Ultra. Plain Kotlin and Android Views, no libraries, so it starts fast and stays small.

## What it does
- Two home screens: the cover and the inner display each keep their own layout, grid and dock. The inner grid leaves a gap over the fold.
- Icon engine: 25 hand-drawn system icons, and every other app re-lit on the same tile. Styles: Lumen, Glass, Night, Tinted, Original. Shapes: Squircle, Circle, Rounded, Petal, Cookie.
- Widgets: 7 built in (Big clock, Analog clock, Month, Today, Battery, Storage, Search) plus any widget from installed apps, with resize.
- App drawer: swipe up. Search by prefix, initials or loose match; Enter opens the best result.
- Folders, drag and drop, app shortcuts, hidden apps, notification dots, 5 wallpapers, 4 page effects, backup and restore.

## Build
```
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew testDebugUnitTest assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```
`local.properties` needs `sdk.dir`. The release build is signed with this Mac's debug key, so updates install over each other.

## Test on both screens
Emulator `lumen_fold` (1968x2184, 420 dpi). `adb shell wm size 1080x2520` folds it, `adb shell wm size reset` unfolds it.
These are Fold7 pixel sizes; the Fold 8 Ultra's were not confirmed. The layout adapts to any size.
`IconSheet` in the debug build shows every icon in every style.

## Where things are
`Logic` grid and search rules (unit tested), `Icons` artwork, `Repo` apps and icon cache, `Root` touch and drag, `Home` pages and dock, `Drawer`, `Panels` menus and settings, `Builtins` widgets, `Walls` wallpapers.

## Next ideas
Per-app icon and name editing, icon packs, widget stacks, weather widget, double-tap to lock, contacts in search.
