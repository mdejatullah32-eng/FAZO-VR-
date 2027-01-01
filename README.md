# FAZO VR

FAZO VR is an Android Kotlin/OpenGL ES 2.0 phone-based immersive room prototype.

## Current features
- Native Kotlin Android app
- OpenGL ES 2.0 3D room
- Immersive landscape display
- Rotation-vector / game-rotation-vector head orientation when available
- Touch-drag look control as a sensor fallback
- On-screen controls: 2D view, side-by-side stereo preview, recenter, reset
- GitHub Actions build, APK output verification and artifact upload

## Stereo preview limitations
The side-by-side mode is a basic stereoscopic preview. It does not include Cardboard lens distortion,
per-device interpupillary-distance calibration, a validated headset profile, positional 6DoF tracking,
hand tracking, controller input, or passthrough. Use a compatible phone viewer and stop if you feel
eye strain or dizziness. The app does not claim to replace a Meta Quest headset.

## Device requirements
- Android 6.0 (API 23) or newer
- OpenGL ES 2.0
- Rotation sensor recommended; touch control remains available without it

## Build
Use JDK 17 and Gradle 8.9:
`gradle --no-daemon :app:assembleDebug`

APK output:
`app/build/outputs/apk/debug/app-debug.apk`

## Next engineering milestones
- Cardboard-compatible lens distortion and headset calibration
- Proper 360-degree equirectangular video playback on an inward-facing sphere
- Optional controller and hand-input integrations where hardware and SDKs support them
- Real positional tracking only with suitable tracking hardware / platform support
