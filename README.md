# NEXUS Launcher — alpha 0.4.0

NEXUS is an Android home-screen launcher built around an infinite, pannable desktop and a Liquid Glass-inspired interface.
Tested build target: Infinix GT 30 Pro (Android 15, XOS), minSdk 29.

## What works

- **Main menu** (opens when you tap the NEXUS icon; the Home button goes straight to the desktop when NEXUS is the default launcher). Sections on the left panel: Home, Settings, Look, Access, Backup, Guide, Help, About. Backup writes the layout, folders (with photos), NEXUS widgets, wallpaper and settings into one .zip and restores them (widgets of other apps are not included).
- **Screen rotation** is off by default (always upright); it can be switched on in Settings.
- **Infinite canvas**: one-finger pan with inertia, two-finger pinch zoom, double-tap on empty space returns to the centre.
- **Desktop grid**: a fine grid where a normal shortcut covers 4×4 cells (the shortcut size did not change) and can be shrunk to 3×3 or 2×2 from its menu. Shortcuts snap to the grid and may overlap; the one you moved last is on top. Widgets align to the same cells and resize in whole cells. The grid is only shown while something is being moved, and the target block is highlighted. Snapping and the grid can be switched off in settings; *Edit menu → Snap icons to grid* tidies everything and removes overlaps.
- **Dock = Favorites**: six slots, empty on the first start. The first six entries of the Favorites list are the Dock. Apps installed later are added automatically (Dock first, then the list).
- **Folders** work like normal shortcuts: they live on the desktop, in Favorites and in the Dock (one shared folder), come in sizes 2×2 … 6×6, and show their first nine apps (or your own photo) on the icon. Opening one shows a 3×3 grid with a light blur; more than nine apps either scroll or form pages (chosen in the folder menu). A folder opens with a tap and grows out of its icon; tap empty space or pinch in to close. Drop an app exactly on another shortcut or folder (desktop, Dock or Favorites list) to merge them. Apps can be dragged out of a folder, reordered inside it, or dragged onto the trash. An app is never both on the desktop and in a folder; in Favorites and the Dock it can be both.
- **Shortcut sizes**: 2×2, 3×3, 4×4 (normal), 5×5, 6×6 grid cells, from the shortcut menu.
- **NEXUS widgets** (picker → "Виджеты NEXUS"): big clock, clock with date, calendar, strip. They show the time in the device's own time zone, the weekday, day and month, follow time and time-zone changes, and show a New Year greeting from 00:00 to 01:00 on January 1st. They are transparent (a soft text shadow keeps them readable). No weather (it would need internet and location).
- **Notification marks**: apps that have a notification right now get an orange outline (or an orange dot at the top right; or nothing, chosen in settings). This needs *Notification access* for NEXUS in Android settings; only the app names are read, never the notification text. Ongoing notifications (music, navigation) are ignored.
- **Fast icons**: decoded icons live in memory for the whole process and in a PNG cache on disk, the apps you see first load first, and the app list is refreshed only when something is installed, updated or removed. The wallpaper is cached the same way.
- **Panel** (swipe up on the Dock): *Favorites* and *All apps*. Swipe right-to-left switches Favorites → All apps, left-to-right goes back. Swipe down (at the top of the list or on the header) closes it.
- **Touch handling**: a finger that moves is never a long press; a touch that only stops a scrolling list does nothing. Long press without movement opens the action menu on release, long press with movement drags the icon.
- **Drag and drop**: canvas ⇄ Dock ⇄ panel, drag to the trash to remove a shortcut (never uninstalls), edge auto-scroll while dragging.
- **Folders** in Favorites (create / edit / dissolve from the app menu); folders can sit in the Dock.
- **Modal windows**: while a window or sheet is open, nothing underneath can be touched.
- **Widgets**: own picker listing every widget provider of every profile, proper bind and configure flow, move / resize / remove on the canvas (long-press a widget).
- **Wallpaper** from the gallery with parallax, default animated gradient otherwise.
- **Sorting**: name, APK size, install date, update date, last launch and launch frequency (the last two need Android's *Usage access*; without it the launcher explains why instead of showing invented data).
- **Liquid Glass**: real backdrop blur (Android 12+), tint, moving specular sheen driven by phone tilt and camera movement, adjustable transparency / blur / highlights / corner radius / animation strength, three graphics modes (maximum, balanced, power saver).
- Edit menu on long press of empty space: add app, add widget, wallpaper, overview of the whole space, centre camera, snap icons to a grid, settings.
- Home button closes every window.

## Known limits

- With snapping turned off, icons are placed freely and may overlap.
- Widgets that are static do not start a pan when touched (the widget owns the touch); pan from empty space.
- APK sharing copies the base APK only; split-APK apps may not install from it.
- The debug APK is signed with the key in `app/debug.keystore`. That key is public, so use it for testing only.

## Build

Requirements: JDK 17+, Android SDK Platform 37.2 and Build Tools 36.0.0+, a current Android Studio that opens AGP 9.5 projects.

```bash
./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.

Every push to `main` is also built by GitHub Actions (`.github/workflows/build-apk.yml`); the newest APK is published under *Releases → build-latest*.

After installing, choose **NEXUS Launcher** in Android Settings → Apps → Default apps → Home app.

## Before a public release

- Replace the public debug keystore with a private release key.
