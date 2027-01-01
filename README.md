# FAZO VR

FAZO VR is a native Kotlin Android immersive-room prototype designed as a phone-based VR launcher experience.

## Current features
- Native Android app with immersive landscape presentation
- OpenGL ES 2.0 3D virtual lounge
- Rotation-vector head-look support when the device has a compatible sensor
- Touch-drag look controls and recenter
- Side-by-side stereo preview with adjustable virtual eye separation
- Floating, movable and resizable WebView windows
- Browser shortcuts for Facebook, TikTok, Messenger and web search
- Installed-app launcher for games and other launchable apps
- 360-degree spherical video playback from a user-selected local video
- Camera-based hand landmark detection preview using MediaPipe (experimental)
- Basic pinch/open-hand detection feedback
- Settings for virtual eye separation, media volume and screen brightness
- External joystick and D-pad look input
- GitHub Actions debug APK build and artifact upload

## Important hardware and feature limits
- This is a phone-based VR-style launcher, not a Meta Quest replacement.
- Side-by-side stereo is a preview mode; Cardboard lens distortion and a validated headset profile are not included.
- The IPD slider changes virtual camera separation only. It does not calibrate physical headset lenses.
- Phone rotation sensors provide rotational head-look only, not true 6DoF positional tracking.
- Hand tracking is experimental camera landmark detection. It currently reports hand/pinch state and does not provide system-wide gesture control.
- Passthrough, Quest controller tracking, room-scale tracking and native Quest runtime integration are not included.
- Website login and playback behavior depend on each website and its Android WebView compatibility.
- Performance and camera support must be verified on each target device.

## Android requirements
- Android 7.0 (API 24) or newer
- OpenGL ES 2.0
- Rotation sensor recommended; touch controls remain available without it
- Camera permission is requested only when opening the experimental hand-tracking preview

## Build
Use JDK 17 and Gradle 8.9:

```bash
gradle --no-daemon :app:assembleDebug
```

The GitHub Actions workflow downloads the MediaPipe hand-landmarker model, builds the debug APK, verifies the output and uploads the APK as an artifact.

APK output: `app/build/outputs/apk/debug/app-debug.apk`

## Batash VR-inspired interaction work

FAZO VR is independently implemented and is not a copy or modified build of Batash VR.
The hand-first interaction and sensorless head-look goals were inspired by **Batash VR by P-Tanjim**:
https://github.com/P-Tanjim/batash-vr

Current implementation milestone:
- Rear-camera MediaPipe hand landmark tracking without a blocking camera preview.
- Index-finger cursor overlay and pinch-edge click dispatch into FAZO's app/window UI.
- A low-resolution scene-motion estimator that provides a gyro-free head-look fallback when no rotation sensor is available.
- Camera access starts only when the user enables Hand Control and is released when stopped or when the app leaves the foreground.

The camera-motion fallback is an early implementation, not validated 6DoF tracking. Hand accuracy, camera orientation and interaction latency still require real-device testing.

## Reference study and next milestones

See [docs/BATASH_REFERENCE_STUDY.md](docs/BATASH_REFERENCE_STUDY.md) for the Batash VR feature mapping, implementation boundaries, attribution and engineering priorities. The most important desktop gap identified there is a persistent window shelf for restoring minimized windows.
