# FAZO VR

FAZO VR is a Kotlin Android immersive-room prototype built with OpenGL ES 2.0.

## Implemented
- Native Kotlin Android app and immersive landscape mode
- OpenGL ES 2.0 3D room
- Rotation-vector / game-rotation-vector orientation tracking when supported
- Touch-drag look control
- Side-by-side stereo preview
- Recenter and reset controls
- Adjustable virtual eye separation (IPD slider)
- Basic external joystick and D-pad look input
- GitHub Actions APK build, output verification and artifact upload

## Important limitations
- The IPD slider changes virtual camera separation only. It is not optical headset calibration.
- Stereo preview does not yet apply Cardboard lens distortion or a validated headset profile.
- No 360-degree video player is included yet.
- 6DoF positional tracking, hand tracking and passthrough are not implemented. They require additional supported hardware and platform SDKs; phone orientation sensors alone cannot provide true 6DoF or hand tracking.
- A connected gamepad can control view direction, but there is no full VR controller pose or button mapping.

## Device requirements
- Android 6.0 (API 23) or newer
- OpenGL ES 2.0
- Rotation sensor recommended; touch and supported gamepad controls are available as alternatives

## Build
Use JDK 17 and Gradle 8.9:
`gradle --no-daemon :app:assembleDebug`

APK output:
`app/build/outputs/apk/debug/app-debug.apk`
