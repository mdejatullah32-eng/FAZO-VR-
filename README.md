# FAZO VR

First native Android prototype for a phone-based immersive 3D room.

## Included
- Kotlin Android app
- OpenGL ES 2.0 room renderer
- Landscape immersive fullscreen
- Rotation-vector sensor tracking when available
- Touch-drag fallback
- GitHub Actions debug APK workflow

## Build
Use JDK 17 and Gradle 8.9 or compatible:
`gradle :app:assembleDebug`

APK output:
`app/build/outputs/apk/debug/app-debug.apk`

## Not yet included
This is not a complete Meta Quest replacement. Stereo split-screen, Cardboard lens
calibration, 6DoF, hand tracking, controllers, passthrough, and a full VR launcher
are later milestones. Sensor support is device-dependent.
