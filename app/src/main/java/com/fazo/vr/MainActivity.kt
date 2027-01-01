package com.fazo.vr

import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.MediaPlayer
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : ComponentActivity(), SensorEventListener {
    private lateinit var surface: GLSurfaceView
    private lateinit var renderer: RoomRenderer
    private lateinit var sensors: SensorManager
    private var rotationSensor: Sensor? = null
    private var lastX = 0f
    private var lastY = 0f
    private var videoPlayer: MediaPlayer? = null
    private lateinit var root: FrameLayout
    private lateinit var launcherPanel: LinearLayout
    private lateinit var homeButton: Button
    private var webPanel: LinearLayout? = null
    private var webView: WebView? = null
    private var handLandmarker: HandLandmarker? = null
    private var handExecutor: java.util.concurrent.ExecutorService? = null
    private var handDialog: AlertDialog? = null
    private var handStatus: TextView? = null
    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startHandTrackingPreview() else AlertDialog.Builder(this).setMessage("Camera permission is needed for hand gesture detection.").setPositiveButton("OK", null).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()
        renderer = RoomRenderer()
        surface = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setPreserveEGLContextOnPause(true)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            isFocusable = true
            isFocusableInTouchMode = true
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { lastX = event.x; lastY = event.y; true }
                    MotionEvent.ACTION_MOVE -> {
                        renderer.drag(event.x - lastX, event.y - lastY)
                        lastX = event.x; lastY = event.y; true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                    else -> false
                }
            }
        }
        root = FrameLayout(this)
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))
        buildLauncher()
        setContentView(root)
        sensors = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        rotationSensor = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    }

    private fun buildLauncher() {
        // Quest-inspired system dashboard: compact floating home dock over the 3D room.
        launcherPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            setBackgroundColor(0xE90A1725.toInt())
            elevation = dp(18).toFloat()
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleBlock.addView(TextView(this).apply {
            text = "FAZO  VR"
            textSize = 25f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        titleBlock.addView(label("HOME  •  IMMERSIVE SPACE  •  3DoF").apply { textSize = 11f })
        header.addView(titleBlock, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(tile("⟳ Recenter") { renderer.recenter() }, LinearLayout.LayoutParams(dp(116), dp(46)))
        launcherPanel.addView(header)

        launcherPanel.addView(label("QUICK LAUNCH").apply {
            textSize = 11f
            setPadding(0, dp(8), 0, dp(2))
        })
        val apps = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        apps.addView(tile("🌐 Browser") { openFloatingWeb("https://www.google.com", "Browser") })
        apps.addView(tile("Facebook") { openFloatingWeb("https://m.facebook.com", "Facebook") })
        apps.addView(tile("TikTok") { openFloatingWeb("https://www.tiktok.com", "TikTok") })
        apps.addView(tile("Messenger") { openFloatingWeb("https://www.messenger.com", "Messenger") })
        launcherPanel.addView(apps)

        launcherPanel.addView(label("YOUR SPACE").apply {
            textSize = 11f
            setPadding(0, dp(7), 0, dp(2))
        })
        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        tools.addView(tile("▦ App Library") { showAppLibrary() })
        tools.addView(tile("🎮 Gaming") { showGames() })
        tools.addView(tile("🎬 Cinema") { choose360Video() })
        tools.addView(tile("✋ Hand Tracking") { showHandTrackingInfo() })
        tools.addView(tile("⚙ Settings") { showSettings() })
        launcherPanel.addView(tools)

        val footer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        footer.addView(label("FAZO VR  •  Phone VR Experience").apply { textSize = 10f }, LinearLayout.LayoutParams(0, dp(38), 1f))
        footer.addView(tile("VR / 3D View") {
            renderer.setStereoEnabled(!renderer.isStereoEnabled())
        }, LinearLayout.LayoutParams(dp(120), dp(42)))
        footer.addView(tile("Hide") {
            launcherPanel.visibility = View.GONE
            homeButton.visibility = View.VISIBLE
        }, LinearLayout.LayoutParams(dp(90), dp(42)))
        launcherPanel.addView(footer)

        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
        params.setMargins(dp(12), 0, dp(12), dp(12))
        root.addView(launcherPanel, params)

        homeButton = tile("FAZO HOME") {
            launcherPanel.visibility = View.VISIBLE
            homeButton.visibility = View.GONE
        }
        val homeParams = FrameLayout.LayoutParams(dp(148), dp(54), Gravity.BOTTOM or Gravity.END)
        homeParams.setMargins(0, 0, dp(16), dp(16))
        root.addView(homeButton, homeParams)
        homeButton.visibility = View.GONE
    }

    private fun label(value: String) = TextView(this).apply {
        text = value; textSize = 12f; setTextColor(0xFF9CC8D6.toInt()); setPadding(0, dp(3), 0, dp(8))
    }

    private fun tile(name: String, action: () -> Unit) = Button(this).apply {
        text = name; textSize = 13f; isAllCaps = false; setTextColor(Color.WHITE)
        setBackgroundColor(0xFF126A70.toInt()); setPadding(dp(5), 0, dp(5), 0)
        setOnClickListener { action() }
        val p = LinearLayout.LayoutParams(0, dp(54), 1f); p.setMargins(dp(3), dp(3), dp(3), dp(3)); layoutParams = p
    }

    private fun openWeb(url: String, name: String) {
        closeWeb()
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF071521.toInt()) }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val back = tile("← Home") { closeWeb() }
        bar.addView(back, LinearLayout.LayoutParams(dp(100), dp(46)))
        bar.addView(label(name).apply { textSize = 16f }, LinearLayout.LayoutParams(0, dp(46), 1f))
        panel.addView(bar)
        val browser = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            loadUrl(url)
        }
        panel.addView(browser, LinearLayout.LayoutParams(-1, 0, 1f))
        webView = browser; webPanel = panel
        root.addView(panel, FrameLayout.LayoutParams(-1, -1))
        launcherPanel.visibility = View.GONE
    }


    private var floatingCount = 0
    private val floatingWindows = mutableListOf<View>()

    private fun openFloatingWeb(url: String, name: String) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF071521.toInt())
            elevation = dp(12).toFloat()
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF126A70.toInt())
        }
        val heading = TextView(this).apply {
            text = "  $name"
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
        }
        bar.addView(heading, LinearLayout.LayoutParams(0, dp(42), 1f))
        val minimize = Button(this).apply {
            text = "−"; isAllCaps = false; setTextColor(Color.WHITE)
            setBackgroundColor(0xFF126A70.toInt())
            setOnClickListener { card.visibility = View.GONE }
        }
        val close = Button(this).apply {
            text = "×"; isAllCaps = false; setTextColor(Color.WHITE)
            setBackgroundColor(0xFF9D3434.toInt())
            setOnClickListener { closeFloatingWindow(card) }
        }
        bar.addView(minimize, LinearLayout.LayoutParams(dp(44), dp(42)))
        bar.addView(close, LinearLayout.LayoutParams(dp(44), dp(42)))
        card.addView(bar)
        val browser = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            loadUrl(url)
        }
        card.addView(browser, LinearLayout.LayoutParams(-1, 0, 1f))
        val resize = TextView(this).apply {
            text = "Drag title to move  •  Resize from bottom-right"
            textSize = 10f; gravity = Gravity.CENTER
            setTextColor(0xFFB9D8E0.toInt())
            setBackgroundColor(0xFF102B3A.toInt())
        }
        card.addView(resize, LinearLayout.LayoutParams(-1, dp(26)))
        val w = (resources.displayMetrics.widthPixels * 0.78f).toInt().coerceAtLeast(dp(220))
        val h = (resources.displayMetrics.heightPixels * 0.58f).toInt().coerceAtLeast(dp(220))
        val p = FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.START)
        val offset = dp(24) * (floatingCount++ % 5)
        p.leftMargin = dp(18) + offset
        p.topMargin = dp(70) + offset
        root.addView(card, p)
        floatingWindows.add(card)
        var downX = 0f; var downY = 0f; var startLeft = p.leftMargin; var startTop = p.topMargin
        bar.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { root.bringChildToFront(card); downX=event.rawX; downY=event.rawY; startLeft=p.leftMargin; startTop=p.topMargin; true }
                MotionEvent.ACTION_MOVE -> {
                    p.leftMargin = (startLeft + event.rawX-downX).toInt().coerceIn(0, (root.width-card.width).coerceAtLeast(0))
                    p.topMargin = (startTop + event.rawY-downY).toInt().coerceIn(0, (root.height-card.height).coerceAtLeast(0))
                    card.layoutParams = p; true
                }
                else -> false
            }
        }
        resize.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX=event.rawX; downY=event.rawY; startLeft=card.width; startTop=card.height; true }
                MotionEvent.ACTION_MOVE -> {
                    p.width = (startLeft + event.rawX-downX).toInt().coerceIn(dp(220), root.width-p.leftMargin)
                    p.height = (startTop + event.rawY-downY).toInt().coerceIn(dp(180), root.height-p.topMargin)
                    card.layoutParams = p; true
                }
                else -> false
            }
        }
    }

    private fun closeFloatingWindow(card: View) {
        floatingWindows.remove(card)
        val browser = (card as? LinearLayout)?.getChildAt(1) as? WebView
        browser?.stopLoading()
        browser?.loadUrl("about:blank")
        browser?.destroy()
        root.removeView(card)
    }

    private fun closeWeb() {
        webView?.stopLoading(); webView?.destroy(); webView = null
        webPanel?.let { root.removeView(it) }; webPanel = null
        launcherPanel.visibility = View.VISIBLE
    }

    private fun showAppLibrary() {
        val pm = packageManager
        val launchable = pm.getInstalledApplications(0).mapNotNull { app ->
            val launch = pm.getLaunchIntentForPackage(app.packageName)
            if (launch != null && app.packageName != packageName) {
                Triple(pm.getApplicationLabel(app).toString(), app.packageName, launch)
            } else null
        }.sortedBy { it.first.lowercase() }

        if (launchable.isEmpty()) {
            AlertDialog.Builder(this).setTitle("FAZO App Library")
                .setMessage("No launchable apps were found on this device.")
                .setPositiveButton("OK", null).show()
            return
        }

        val names = launchable.map { "▣  ${it.first}" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("FAZO App Library")
            .setItems(names) { _, which ->
                try { startActivity(launchable[which].third) } catch (_: Exception) {
                    AlertDialog.Builder(this).setMessage("This app could not be opened.")
                        .setPositiveButton("OK", null).show()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showGames() {
        val pm = packageManager
        val launchable = pm.getInstalledApplications(0).mapNotNull { app ->
            val launch = pm.getLaunchIntentForPackage(app.packageName)
            if (launch != null && app.packageName != packageName) Pair(pm.getApplicationLabel(app).toString(), launch) else null
        }.sortedBy { it.first.lowercase() }
        if (launchable.isEmpty()) {
            AlertDialog.Builder(this).setTitle("VR Gaming Center").setMessage("No launchable games or apps were found. Install an Android game first.").setPositiveButton("OK", null).show()
            return
        }
        val names = launchable.map { it.first }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Gaming Center • Android apps").setItems(names) { _, which ->
            try { startActivity(launchable[which].second) } catch (_: Exception) { }
        }.setNegativeButton("Close", null).show()
    }

    private fun showHandTrackingInfo() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) startHandTrackingPreview()
        else cameraPermission.launch(android.Manifest.permission.CAMERA)
    }

    private fun startHandTrackingPreview() {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(8)); setBackgroundColor(0xFF071521.toInt()) }
        val preview = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        handStatus = label("Starting camera hand detector…")
        layout.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
        layout.addView(handStatus, LinearLayout.LayoutParams(-1, dp(44)))
        handDialog = AlertDialog.Builder(this).setTitle("FAZO Hand Tracking • Beta").setView(layout).setNegativeButton("Stop") { _, _ -> stopHandTracking() }.create()
        handDialog?.setOnDismissListener { stopHandTracking() }; handDialog?.show()
        try {
            val base = com.google.mediapipe.tasks.core.BaseOptions.builder().setModelAssetPath("hand_landmarker.task").build()
            val options = HandLandmarker.HandLandmarkerOptions.builder().setBaseOptions(base).setRunningMode(RunningMode.IMAGE).setNumHands(2).setMinHandDetectionConfidence(0.55f).setMinHandPresenceConfidence(0.5f).setMinTrackingConfidence(0.5f).build()
            handLandmarker = HandLandmarker.createFromOptions(this, options)
            val providerFuture = ProcessCameraProvider.getInstance(this)
            providerFuture.addListener({
                try {
                    val provider = providerFuture.get()
                    val cameraPreview = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    handExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
                    analysis.setAnalyzer(handExecutor!!) { image ->
                        try {
                            val bitmap = image.toBitmap()
                            val result = handLandmarker?.detect(BitmapImageBuilder(bitmap).build())
                            val pinch = result?.landmarks()?.any { points ->
                                if (points.size > 8) { val dx = points[4].x() - points[8].x(); val dy = points[4].y() - points[8].y(); kotlin.math.sqrt(dx * dx + dy * dy) < 0.055f } else false
                            } ?: false
                            val count = result?.landmarks()?.size ?: 0
                            runOnUiThread { handStatus?.text = if (count == 0) "No hand detected • show palm to camera" else "Hands: " + count + " • " + if (pinch) "PINCH detected" else "Open hand detected" }
                            bitmap.recycle()
                        } catch (_: Exception) { runOnUiThread { handStatus?.text = "Processing camera frame…" } } finally { image.close() }
                    }
                    provider.unbindAll(); provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, cameraPreview, analysis)
                } catch (e: Exception) { handStatus?.text = "Camera unavailable: " + e.localizedMessage }
            }, mainExecutor)
        } catch (e: Exception) { handStatus?.text = "Model initialization failed: " + e.localizedMessage }
    }

    private fun stopHandTracking() {
        try { ProcessCameraProvider.getInstance(this).get().unbindAll() } catch (_: Exception) { }
        handExecutor?.shutdownNow(); handExecutor = null
        handLandmarker?.close(); handLandmarker = null; handStatus = null
    }


    private fun showSettings() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val ipdText = label("Virtual eye separation: 64 mm")
        box.addView(ipdText)
        val slider = SeekBar(this).apply {
            max = 30; progress = 19
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                    val mm = 45 + progress; renderer.setIpdMillimeters(mm); ipdText.text = "Virtual eye separation: $mm mm"
                }
                override fun onStartTrackingTouch(s: SeekBar?) = Unit
                override fun onStopTrackingTouch(s: SeekBar?) = Unit
            })
        }
        box.addView(slider)
        box.addView(label("Media volume"))
        box.addView(SeekBar(this).apply {
            max = 100; progress = 85
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                    videoPlayer?.setVolume(progress / 100f, progress / 100f)
                }
                override fun onStartTrackingTouch(s: SeekBar?) = Unit
                override fun onStopTrackingTouch(s: SeekBar?) = Unit
            })
        })
        box.addView(label("Screen brightness"))
        box.addView(SeekBar(this).apply {
            max = 100; progress = 80
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                    val params = window.attributes
                    params.screenBrightness = if (progress == 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else progress / 100f
                    window.attributes = params
                }
                override fun onStartTrackingTouch(s: SeekBar?) = Unit
                override fun onStopTrackingTouch(s: SeekBar?) = Unit
            })
        })
        box.addView(label("View mode, head recentering and gamepad look are available from Home. IPD changes virtual camera spacing, not headset lens calibration."))
        AlertDialog.Builder(this).setTitle("FAZO VR Settings").setView(box)
            .setPositiveButton("Recenter") { _, _ -> renderer.recenter() }
            .setNegativeButton("Close", null).show()
    }

    private fun choose360Video() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "video/*" }
        @Suppress("DEPRECATION") startActivityForResult(intent, 3601)
    }

    @Deprecated("Legacy result callback for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 3601 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
        stopVideo()
        renderer.requestVideoSurface { videoSurface ->
            runOnUiThread {
                try {
                    val player = MediaPlayer(); videoPlayer = player
                    player.setDataSource(this, uri); player.setSurface(videoSurface)
                    player.setOnPreparedListener { renderer.showVideo(true); it.start(); showVideoControls() }
                    player.setOnErrorListener { _, _, _ -> renderer.showVideo(false); stopVideo(); true }
                    player.prepareAsync()
                } catch (_: Exception) { renderer.showVideo(false); stopVideo() }
            }
        }
    }

    private fun showVideoControls() {
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(12), dp(8), dp(12), dp(8)) }
        controls.addView(tile("Pause / Play") {
            videoPlayer?.let { player -> if (player.isPlaying) player.pause() else player.start() }
        })
        controls.addView(tile("Stop 360°") { stopVideo(); launcherPanel.visibility = View.VISIBLE })
        AlertDialog.Builder(this).setTitle("FAZO VR Cinema").setMessage("360° video is playing. Use head movement to look around.")
            .setView(controls).setOnCancelListener { }
            .setPositiveButton("Close controls", null).show()
    }

    private fun stopVideo() {
        renderer.showVideo(false)
        videoPlayer?.let { p -> try { if (p.isPlaying) p.stop() } catch (_: IllegalStateException) { }; p.reset(); p.release() }
        videoPlayer = null
    }

    override fun onBackPressed() {
        // Close the foremost floating app first, like a desktop/VR window manager.
        val topWindow = floatingWindows.lastOrNull { it.visibility == View.VISIBLE }
        if (topWindow != null) {
            closeFloatingWindow(topWindow)
        } else if (webPanel != null) {
            closeWeb()
        } else {
            launcherPanel.visibility = View.VISIBLE
            homeButton.visibility = View.GONE
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    override fun onResume() {
        super.onResume(); hideSystemUi(); surface.onResume()
        rotationSensor?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }
    override fun onPause() {
        sensors.unregisterListener(this)
        videoPlayer?.let { if (it.isPlaying) it.pause() }
        // Release camera and MediaPipe resources whenever the app leaves the foreground.
        // The user can reopen Hand Tracking from Home after returning to the app.
        if (handDialog?.isShowing == true) handDialog?.dismiss()
        stopHandTracking()
        surface.onPause()
        super.onPause()
    }
    override fun onDestroy() {
        stopHandTracking()
        closeWeb()
        stopVideo()
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_GAME_ROTATION_VECTOR && event.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return
        val matrix = FloatArray(9); val orientation = FloatArray(3)
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        SensorManager.getOrientation(matrix, orientation)
        renderer.setSensorOrientation(orientation[0], orientation[1])
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK && event.action == MotionEvent.ACTION_MOVE) {
            renderer.setGamepadLook(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y)); return true
        }
        return super.onGenericMotionEvent(event)
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> renderer.nudgeGamepadLook(-0.08f, 0f)
            KeyEvent.KEYCODE_DPAD_RIGHT -> renderer.nudgeGamepadLook(0.08f, 0f)
            KeyEvent.KEYCODE_DPAD_UP -> renderer.nudgeGamepadLook(0f, -0.08f)
            KeyEvent.KEYCODE_DPAD_DOWN -> renderer.nudgeGamepadLook(0f, 0.08f)
            else -> return super.onKeyDown(keyCode, event)
        }; return true
    }
    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }
}