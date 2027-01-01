# Batash VR reference study for FAZO VR

This document records useful public design ideas from [Batash VR by P-Tanjim](https://github.com/P-Tanjim/batash-vr) and maps them to FAZO VR's independent implementation.

> Batash VR's Android source code is not published. This is a feature and interaction study, not a port, decompile, or copy. FAZO VR keeps its own implementation and assets.

## Reference ideas and FAZO implementation

| Public Batash VR idea | FAZO VR implementation | Current boundary |
| --- | --- | --- |
| Hand-first pointing and pinch click | MediaPipe Tasks Vision Hand Landmarker, fingertip cursor, pinch-edge click dispatch | Experimental; camera, lighting, mirroring and latency need device testing |
| Head-look without a gyroscope | SceneMotionEstimator estimates image movement when no rotation sensor is present | Rotational fallback only; not positional tracking or 6DoF |
| Room-scale virtual environment | RoomRenderer renders an OpenGL ES 2.0 3D room | Phone-view scene; not a full room-mapping engine |
| Floating browser and utility windows | Android FrameLayout desktop with movable/resizable WebView cards | Windows are app-owned panels, not Android system-wide windows |
| Built-in cinema | OpenGL sphere with MediaPlayer surface for user-selected 360-degree video | Local 360 video playback; 3D formats and streaming integrations are not guaranteed |
| Mouse, keyboard and controller alternatives | Touch drag, keyboard/D-pad and joystick look input | Controller mapping and broad hardware compatibility need testing |
| Installed apps and website apps | FAZO App Library and browser shortcuts | Android launch restrictions and each website's WebView support apply |

## What is deliberately not copied

- Batash VR source code, which is not publicly published.
- Batash VR APK binaries.
- Batash VR screenshots, banner, demo GIF, icons, or other artwork as FAZO product assets.
- BatashPC executable or companion implementation.

The public BatashPC archive in the reference pack is not required to build FAZO VR. It is not integrated into FAZO VR.

## Engineering priorities

### P0: stability and device verification
1. Build and install the debug APK on the target phone.
2. Verify cold start, Home, App Library, Browser, floating-window close/minimize, Back navigation and app resume.
3. Test camera permission denial, camera busy/unavailable, and stopping hand tracking.
4. Check that camera and MediaPipe resources are released when the app backgrounds.
5. Measure frame rate, memory use, heat and battery drain on the actual device.

### P1: desktop interaction
1. Add a visible window shelf so minimized windows can be restored.
2. Make active-window focus and z-order clear.
3. Improve touch and hand-cursor targeting for window controls.
4. Add persistent window bounds and user preferences.

### P2: VR quality
1. Add validated headset profiles and lens-distortion correction before claiming headset-calibrated stereo.
2. Tune stereo separation and field of view using actual headset tests.
3. Improve low-light and fast-hand behavior, with clear feedback when tracking is lost.
4. Keep the no-gyro fallback clearly labelled as an experimental rotational estimate.

## Build and validation

The Android project is built by the GitHub Actions workflow at .github/workflows/android.yml. A successful CI build proves that the project compiles and the APK artifact is produced; it does not prove real-device camera, headset, hand-tracking, thermal, or performance behavior.

## Attribution

Reference project: **Batash VR by P-Tanjim**  
https://github.com/P-Tanjim/batash-vr

Use the upstream repository's current license and credits for any future use of its materials. This document is an original engineering summary for FAZO VR.
