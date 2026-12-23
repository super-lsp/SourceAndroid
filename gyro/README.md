# Optional phone gyro aiming for SourceAndroid 0.1.9

The five Java files in this directory implement gyro aiming independently of Steam routing and the launcher translation patch. The settings labels are currently in Simplified Chinese. The community build injects the entry points with [gyro_patch.py](../gyro_patch.py). For a source integration, wire the same calls into the Android project directly.

## Source integration

- Put [GyroMotion](GyroMotion.java), [GyroConfig](GyroConfig.java), [GyroSettings](GyroSettings.java) and [GyroGame](GyroGame.java) in `com.sourceandroid`. Put [GyroMouse](GyroMouse.java) in `org.libsdl.app` for access to SDL's protected surface and motion listener. Keep the original SDL and launcher classes. Exclude `stubs/` and `test/` from production.
- In `LauncherActivity.renderTools`, call `GyroSettings.add(this, parent, skin)` after the display and controls row. The dialog offers a live preview, still calibration, independent gains and inversion, and a dead zone. It saves a small private AtomicFile so the separate game process can read the settings on resume.
- In `GameActivity.onCreate`, call `GyroGame.userDirectory(userDir)` after recovering the active user directory. In `onResume`, call `GyroGame.resume(this)` after SDL resumes. Call `GyroGame.pause(this)` before SDL pauses or is destroyed.
- In `dispatchTouchEvent`, call `GyroGame.touch(event)` and pass the original event to `super.dispatchTouchEvent(event)`, returning its result. This tracks fingers on visible, persistent `+zoom` buttons without consuming touch input.

## Behavior and limits

Gyro aiming defaults to off. Global mode checks window focus, the SDL surface and relative mouse mode. Hold mode additionally requires the touch zoom button to be held. It does not detect weapon scope state or latch when the user releases the button. Input is sampled at a requested 100 Hz, mapped to the current display rotation, integrated using sample timestamps and sent through SDL's existing relative mouse input. No new permission or native library change is required.

The 0.1.9 ARM64 build was tested on a OnePlus phone running Android 16. After still calibration the player confirmed hands-off camera motion in both directions on `c1m1_hotel` by moving the phone without touching the screen. Physical ARMv7 and hold-to-aim gameplay still need testing. The community APK is signed separately from upstream.

## Tests

Run `python -B -m unittest -v test_build test_route test_gyro` from the repository root with JDK 21. [GyroMotionTest](test/GyroMotionTest.java) checks sample timing, display rotation, precision, drift, calibration, interruption and multi-touch. [GyroRuntimeSmoke](test/GyroRuntimeSmoke.java) checks Android/SDL signatures, layout parsing and settings persistence against the actual APK. The [module notes](../docs/modules/SA-003-陀螺仪瞄准.md) describe the Android test setup.
