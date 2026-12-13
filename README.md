# NEXUS Launcher — alpha 0.1.0

NEXUS is an Android home-screen launcher prototype built around an infinite, pannable desktop and a Liquid Glass-inspired interface.

## Current prototype

Implemented in source:

- Android `HOME` intent filter, so Android can offer NEXUS as the default home app.
- Infinite canvas with one-finger panning and two-finger pinch zoom.
- Double-tap on empty desktop space resets the camera to the centre.
- Six-slot bottom Dock, fixed to the screen; swipe upward on the Dock opens the launcher panel.
- The first six entries in the saved shortcuts list mirror the six Dock positions.
- The panel has a four-column shortcut grid and a separate All Apps mode, switched by a right swipe with a fade/scale replacement animation.
- Search plus sorting by name, APK file size, installation date and update date; reverse-order toggle.
- New launcher-visible apps are reconciled into the shortcuts list when NEXUS resumes.
- Long-press drag from the panel to the Dock moves an app to the front of the Dock order; drag to the trash target removes a shortcut from Favorites without uninstalling the app.
- Long-press app actions: place on canvas, pin to Dock, remove from Favorites, open Android app info, uninstall through Android's system confirmation, and share the base APK through FileProvider.
- Native Android widget picker and `AppWidgetHost` rendering path; widget IDs and canvas positions are persisted.
- Settings for min/max canvas zoom, returning to the last camera position, and graphics intensity presets.
- Persistent shortcut order, desktop icon positions, widget IDs and launcher settings.

## Important alpha limitations

This is an early source prototype, not a finished production launcher.

- The glass surfaces currently use translucent gradients, highlights and shadows. True real-time backdrop blur/refraction is not yet implemented.
- The graphics preset changes the glass intensity, but it does not yet implement a full GPU quality governor.
- The camera currently pans directly; inertial fling/decay is not yet implemented.
- Apps can be placed on the canvas from their action sheet. Dragging directly from the app panel onto the canvas is not implemented yet.
- Dock drop-to-pin is implemented; direct item-to-item reordering within Dock still needs polish.
- The system widget host and picker are wired, but interactive widget move/resize handles and removal controls are not yet implemented.
- Wallpaper picker and wallpaper parallax are not yet implemented.
- APK sharing copies the base APK. Some modern apps are split packages and require additional split APKs, so a shared base APK may not be independently installable.
- The project has not yet been compiled in an Android SDK environment or tested on an Infinix GT 30 Pro.

## Build

Requirements:

- JDK 17 or newer.
- Android SDK Platform 37.2 (compileSdk 37.2) and Android Build Tools 36.0.0 or newer.
- Android Gradle Plugin 9.5.0 / Gradle 9.6.0. The included `gradlew` and `gradlew.bat` bootstrap the pinned Gradle distribution on first use.
- A current Android Studio release capable of opening AGP 9.5 projects.

From the project directory:

```bash
./gradlew :app:assembleDebug
```

On Windows:

```bat
gradlew.bat :app:assembleDebug
```

The debug APK, once built, will be at `app/build/outputs/apk/debug/app-debug.apk`.

After installing, open Android Settings → Apps → Default apps → Home app and select **NEXUS Launcher**. Exact labels can vary by XOS version.

## Project identity

- Application ID: `com.nexus.launcher`
- Version: `0.1.0-alpha`
- Minimum Android API: 29
- Compile SDK: 37.2
- Target SDK: 36
