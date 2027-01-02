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
    private var handCursor: TextView? = null
    private var handControlPanel: LinearLayout? = null
    @Volatile private var wasPinching = false
    @Volatile private var handModelDownloadInProgress = false
    private val sceneMotionEstimator = SceneMotionEstimator()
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
        // Full-screen Quest-inspired home shell. The 3D room remains rendered behind this
        // translucent desktop; this is intentionally a complete home screen, not a bottom dock.
        launcherPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(10))
            setBackgroundColor(0xE8101B2B.toInt())
            elevation = dp(20).toFloat()
        }

        fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER_VERTICAL
            }

        fun actionButton(caption: String, width: Int = 0, action: () -> Unit): Button =
            Button(this).apply {
                text = caption
                textSize = 12f
                isAllCaps = false
                setTextColor(Color.WHITE)
                setBackgroundColor(0xFF19364A.toInt())
                setPadding(dp(6), 0, dp(6), 0)
                minHeight = dp(42)
                setOnClickListener { action() }
                layoutParams = LinearLayout.LayoutParams(
                    if (width > 0) dp(width) else 0, dp(44),
                    if (width > 0) 0f else 1f
                ).apply { setMargins(dp(3), dp(2), dp(3), dp(2)) }
            }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(2), dp(8), dp(8))
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(text("FAZO HOME", 23f, Color.WHITE, true))
        brand.addView(text("Your virtual space  •  Desktop", 10f, 0xFF9CBACB.toInt()))
        top.addView(brand, LinearLayout.LayoutParams(0, dp(48), 1f))
        top.addView(text("●  Connected     ◉  VR Ready", 10f, 0xFF8BD8C8.toInt()))
        top.addView(actionButton("⟳ Recenter", 104) { renderer.recenter() })
        top.addView(actionButton("×", 42) {
            launcherPanel.visibility = View.GONE
            homeButton.visibility = View.VISIBLE
        })
        launcherPanel.addView(top)

        val divider = View(this).apply { setBackgroundColor(0xFF29465A.toInt()) }
        launcherPanel.addView(divider, LinearLayout.LayoutParams(-1, dp(1)))

        val workspace = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(5))
        }

        // Quest-style navigation rail.
        val rail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(4), dp(7), dp(4))
            setBackgroundColor(0xC91A2A3A.toInt())
        }
        rail.addView(text("  EXPLORE", 10f, 0xFF7FA6B9.toInt(), true))
        rail.addView(actionButton("⌂  Home") { })
        rail.addView(actionButton("▦  App Library") { showAppLibrary() })
        rail.addView(actionButton("🌐  Browser") { openFloatingWeb("https://www.google.com", "Browser") })
        rail.addView(actionButton("🎮  Gaming") { showGames() })
        rail.addView(actionButton("🎬  Cinema") { choose360Video() })
        rail.addView(actionButton("⚙  Settings") { showSettings() })
        rail.addView(actionButton("◇  3D Space") { startActivity(Intent(this, Fazo3DActivity::class.java)) })
        rail.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        rail.addView(text("FAZO VR", 10f, 0xFF6F9DB3.toInt(), true))
        workspace.addView(rail, LinearLayout.LayoutParams(dp(142), -1))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(2), dp(2), dp(2))
        }
        val welcome = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(8), dp(13), dp(8))
            setBackgroundColor(0xFF17364A.toInt())
        }
        welcome.addView(text("Welcome to your space", 20f, Color.WHITE, true))
        welcome.addView(text("Open apps, play games and explore your virtual desktop.", 11f, 0xFFB8D0DC.toInt()))
        content.addView(welcome, LinearLayout.LayoutParams(-1, dp(62)))

        content.addView(text("  QUICK ACCESS", 11f, 0xFF80B9C8.toInt(), true).apply {
            setPadding(0, dp(7), 0, dp(2))
        })
        val quick = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        quick.addView(actionButton("🌐  Browser") { openFloatingWeb("https://www.google.com", "Browser") })
        quick.addView(actionButton("f  Facebook") { openFloatingWeb("https://m.facebook.com", "Facebook") })
        quick.addView(actionButton("♪  TikTok") { openFloatingWeb("https://www.tiktok.com", "TikTok") })
        quick.addView(actionButton("✉  Messenger") { openFloatingWeb("https://www.messenger.com", "Messenger") })
        content.addView(quick)

        content.addView(text("  YOUR APPS & EXPERIENCES", 11f, 0xFF80B9C8.toInt(), true).apply {
            setPadding(0, dp(5), 0, dp(2))
        })
        val experiences = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        experiences.addView(actionButton("▣  All Apps") { showAppLibrary() })
        experiences.addView(actionButton("🎮  Game Center") { showGames() })
        experiences.addView(actionButton("🎥  VR Cinema") { choose360Video() })
        experiences.addView(actionButton("✋  Hand Control") { showHandTrackingInfo() })
        content.addView(experiences)

        content.addView(text("  DESKTOP WINDOWS", 11f, 0xFF80B9C8.toInt(), true).apply {
            setPadding(0, dp(5), 0, dp(2))
        })
        val windows = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        windows.addView(actionButton("＋  New Browser Window") { openFloatingWeb("https://www.google.com", "Browser") })
        windows.addView(actionButton("▣  Open App Library") { showAppLibrary() })
        windows.addView(actionButton("⟳  Recenter View") { renderer.recenter() })
        content.addView(windows)

        val note = text("Tip: open multiple windows, drag their title bars to move them, and use the bottom-right corner to resize.", 10f, 0xFF91AEBE.toInt())
        note.setPadding(dp(4), dp(5), dp(4), 0)
        content.addView(note)
        workspace.addView(content, LinearLayout.LayoutParams(0, -1, 1f))
        launcherPanel.addView(workspace, LinearLayout.LayoutParams(-1, 0, 1f))

        // Persistent universal dock at the bottom, similar to the Quest system bar.
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setBackgroundColor(0xFF172B3B.toInt())
        }
        dock.addView(text("FAZO", 12f, 0xFF7FE0D0.toInt(), true), LinearLayout.LayoutParams(dp(54), dp(40)))
        dock.addView(actionButton("Home") { launcherPanel.visibility = View.VISIBLE; homeButton.visibility = View.GONE })
        dock.addView(actionButton("Apps") { showAppLibrary() })
        dock.addView(actionButton("Browser") { openFloatingWeb("https://www.google.com", "Browser") })
        dock.addView(actionButton("3D Room") { startActivity(Intent(this, Fazo3DActivity::class.java)) })
        dock.addView(actionButton("Stereo VR") { renderer.setStereoEnabled(!renderer.isStereoEnabled()) })
        dock.addView(text("  Phone VR • Head tracking • Gamepad", 9f, 0xFF91AEBE.toInt()))
        launcherPanel.addView(dock)

        root.addView(launcherPanel, FrameLayout.LayoutParams(-1, -1).apply {
            setMargins(dp(8), dp(8), dp(8), dp(8))
        })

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
    private val minimizedWindowButtons = mutableMapOf<View, Button>()
    private var windowShelf: LinearLayout? = null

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
            setOnClickListener { minimizeFloatingWindow(card, name) }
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


    /** Keeps minimized desktop windows reachable from a persistent bottom shelf. */
    private fun minimizeFloatingWindow(card: View, title: String) {
        card.visibility = View.GONE
        val existing = minimizedWindowButtons[card]
        if (existing != null) return

        val shelf = windowShelf ?: LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setBackgroundColor(0xEE102536.toInt())
            elevation = dp(24).toFloat()
        }.also { created ->
            windowShelf = created
            val scroll = android.widget.HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(created)
            }
            val params = FrameLayout.LayoutParams(
                (resources.displayMetrics.widthPixels * 0.78f).toInt().coerceAtLeast(dp(240)),
                dp(54), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { setMargins(dp(8), 0, dp(8), dp(12)) }
            root.addView(scroll, params)
        }

        val restore = Button(this).apply {
            text = "↗  $title"
            textSize = 11f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(0xFF20566A.toInt())
            minHeight = dp(42)
            setOnClickListener {
                card.visibility = View.VISIBLE
                root.bringChildToFront(card)
                minimizedWindowButtons.remove(card)?.let { shelf.removeView(it) }
                if (shelf.childCount == 0) shelf.visibility = View.GONE
            }
        }
        shelf.addView(restore, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(42)
        ).apply { setMargins(dp(3), 0, dp(3), 0) })
        minimizedWindowButtons[card] = restore
        shelf.visibility = View.VISIBLE
        root.bringChildToFront(shelf.parent as View)
    }

    private fun closeFloatingWindow(card: View) {
        floatingWindows.remove(card)
        minimizedWindowButtons.remove(card)?.let { button ->
            windowShelf?.removeView(button)
            if (windowShelf?.childCount == 0) windowShelf?.visibility = View.GONE
        }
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
        val apps = packageManager.getInstalledApplications(0).mapNotNull { app ->
            val launch = packageManager.getLaunchIntentForPackage(app.packageName)
            if (launch != null && app.packageName != packageName) {
                Triple(packageManager.getApplicationLabel(app).toString(), app.packageName, launch)
            } else null
        }.sortedBy { it.first.lowercase() }

        // App Library is a real desktop window, not a modal list. It can stay open
        // beside browser windows and can be moved/minimized/closed like the other panels.
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0B1926.toInt())
            elevation = dp(16).toFloat()
        }
        val titleBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(4), 0)
            setBackgroundColor(0xFF126A70.toInt())
        }
        titleBar.addView(TextView(this).apply {
            text = "▦  FAZO APP LIBRARY"
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, dp(46), 1f))
        val minimize = Button(this).apply {
            text = "−"; isAllCaps = false; setTextColor(Color.WHITE)
            setBackgroundColor(0xFF126A70.toInt())
            setOnClickListener { minimizeFloatingWindow(card, "App Library") }
        }
        val close = Button(this).apply {
            text = "×"; isAllCaps = false; setTextColor(Color.WHITE)
            setBackgroundColor(0xFF9D3434.toInt())
            setOnClickListener { closeFloatingWindow(card) }
        }
        titleBar.addView(minimize, LinearLayout.LayoutParams(dp(42), dp(42)))
        titleBar.addView(close, LinearLayout.LayoutParams(dp(42), dp(42)))
        card.addView(titleBar)

        val search = android.widget.EditText(this).apply {
            hint = "Search installed apps..."
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF8BA6B8.toInt())
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(0xFF172D3D.toInt())
        }
        val searchParams = LinearLayout.LayoutParams(-1, dp(46))
        searchParams.setMargins(dp(10), dp(9), dp(10), dp(5))
        card.addView(search, searchParams)

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(list) }
        card.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        fun renderApps(query: String) {
            list.removeAllViews()
            val filtered = apps.filter { it.first.contains(query, ignoreCase = true) }
            if (filtered.isEmpty()) {
                list.addView(TextView(this).apply {
                    text = if (apps.isEmpty()) "No launchable apps found on this device." else "No apps match your search."
                    textSize = 13f; setTextColor(0xFFB7C9D5.toInt())
                    setPadding(dp(12), dp(18), dp(12), dp(18))
                })
            } else {
                filtered.forEach { app ->
                    val item = Button(this).apply {
                        text = "▣   ${app.first}"
                        textSize = 13f
                        isAllCaps = false
                        gravity = Gravity.START or Gravity.CENTER_VERTICAL
                        setTextColor(Color.WHITE)
                        setBackgroundColor(0xFF17364A.toInt())
                        setPadding(dp(14), 0, dp(10), 0)
                        setOnClickListener {
                            try { startActivity(app.third) }
                            catch (_: Exception) {
                                AlertDialog.Builder(this@MainActivity)
                                    .setMessage("This app could not be opened.")
                                    .setPositiveButton("OK", null).show()
                            }
                        }
                    }
                    val params = LinearLayout.LayoutParams(-1, dp(48))
                    params.setMargins(dp(2), dp(3), dp(2), dp(3))
                    list.addView(item, params)
                }
            }
        }
        renderApps("")
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderApps(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })

        val width = (resources.displayMetrics.widthPixels * 0.72f).toInt().coerceAtLeast(dp(250))
        val height = (resources.displayMetrics.heightPixels * 0.72f).toInt().coerceAtLeast(dp(260))
        val params = FrameLayout.LayoutParams(width, height, Gravity.TOP or Gravity.START)
        params.leftMargin = dp(38)
        params.topMargin = dp(62)
        root.addView(card, params)
        floatingWindows.add(card)

        var downX = 0f
        var downY = 0f
        var startLeft = params.leftMargin
        var startTop = params.topMargin
        titleBar.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    root.bringChildToFront(card)
                    downX = event.rawX; downY = event.rawY
                    startLeft = params.leftMargin; startTop = params.topMargin
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.leftMargin = (startLeft + event.rawX - downX).toInt().coerceIn(0, (root.width - card.width).coerceAtLeast(0))
                    params.topMargin = (startTop + event.rawY - downY).toInt().coerceIn(0, (root.height - card.height).coerceAtLeast(0))
                    card.layoutParams = params
                    true
                }
                else -> false
            }
        }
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

    /** Independent hand-control implementation inspired by Batash VR's interaction ideas. */
    private fun startHandTrackingPreview() {
        if (handLandmarker != null || handModelDownloadInProgress) return
        if (handControlPanel == null) handControlPanel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(6), dp(8), dp(6))
            setBackgroundColor(0xE8172D3D.toInt())
            elevation = dp(18).toFloat()
        }
        if (handStatus == null) handStatus = TextView(this).apply {
            text = "Starting hand control…"; textSize = 12f
            setTextColor(Color.WHITE); gravity = Gravity.CENTER_VERTICAL
        }
        if (handControlPanel!!.childCount == 0) handControlPanel!!.addView(handStatus, LinearLayout.LayoutParams(0, dp(42), 1f))
        if (handControlPanel!!.childCount == 1) handControlPanel!!.addView(Button(this).apply {
            text = "Stop"; isAllCaps = false
            setOnClickListener { stopHandTracking() }
        }, LinearLayout.LayoutParams(dp(76), dp(42)))
        val panelParams = FrameLayout.LayoutParams(dp(310), dp(54), Gravity.TOP or Gravity.END)
        panelParams.setMargins(0, dp(12), dp(12), 0)
        if (handControlPanel!!.parent == null) root.addView(handControlPanel, panelParams)

        if (handCursor == null) {
            handCursor = TextView(this).apply {
                text = "●"; textSize = 30f; setTextColor(0xFF65F4DF.toInt())
                gravity = Gravity.CENTER; elevation = dp(30).toFloat()
                visibility = View.INVISIBLE; isClickable = false; isFocusable = false
            }
            root.addView(handCursor, FrameLayout.LayoutParams(dp(42), dp(42)))
        }
        handCursor?.visibility = View.INVISIBLE
        wasPinching = false
        sceneMotionEstimator.reset()

        val modelFile = java.io.File(filesDir, "hand_landmarker.task")
        if (!modelFile.exists() || modelFile.length() < 1_000_000L) {
            handModelDownloadInProgress = true
            handStatus?.text = "Downloading hand model (one time)…"
            Thread {
                var failure: String? = null
                try {
                    val connection = java.net.URL("https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task").openConnection() as java.net.HttpURLConnection
                    connection.connectTimeout = 20000
                    connection.readTimeout = 60000
                    connection.connect()
                    require(connection.responseCode in 200..299) { "Download HTTP ${connection.responseCode}" }
                    val temp = java.io.File(filesDir, "hand_landmarker.task.tmp")
                    connection.inputStream.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
                    require(temp.length() > 1_000_000L) { "Downloaded model is incomplete" }
                    if (!temp.renameTo(modelFile)) { temp.copyTo(modelFile, overwrite = true); temp.delete() }
                    connection.disconnect()
                } catch (e: Exception) {
                    failure = e.localizedMessage ?: "Network error"
                }
                runOnUiThread {
                    handModelDownloadInProgress = false
                    if (failure == null) startHandTrackingPreview()
                    else handStatus?.text = "Model download failed: $failure"
                }
            }.start()
            return
        }

        try {
            val modelBuffer = java.nio.ByteBuffer.wrap(modelFile.readBytes())
            val base = com.google.mediapipe.tasks.core.BaseOptions.builder()
                .setModelAssetBuffer(modelBuffer).build()
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base).setRunningMode(RunningMode.IMAGE).setNumHands(1)
                .setMinHandDetectionConfidence(0.55f).setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f).build()
            handLandmarker = HandLandmarker.createFromOptions(this, options)
            val providerFuture = ProcessCameraProvider.getInstance(this)
            providerFuture.addListener({
                try {
                    val provider = providerFuture.get()
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    handExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
                    analysis.setAnalyzer(handExecutor!!) { image ->
                        var bitmap: android.graphics.Bitmap? = null
                        try {
                            bitmap = image.toBitmap()
                            if (rotationSensor == null) {
                                sceneMotionEstimator.update(bitmap)?.let { shift ->
                                    renderer.addCameraMotion(shift.first, shift.second)
                                }
                            }
                            val result = handLandmarker?.detect(BitmapImageBuilder(bitmap).build())
                            val points = result?.landmarks()?.firstOrNull()
                            val indexTip = points?.getOrNull(8)
                            val thumbTip = points?.getOrNull(4)
                            val pinch = if (indexTip != null && thumbTip != null) {
                                val dx = indexTip.x() - thumbTip.x()
                                val dy = indexTip.y() - thumbTip.y()
                                kotlin.math.sqrt(dx * dx + dy * dy) < 0.060f
                            } else false
                            val count = result?.landmarks()?.size ?: 0
                            val shouldClick = pinch && !wasPinching
                            wasPinching = pinch
                            if (indexTip != null) {
                                val cursorX = ((1f - indexTip.x()) * root.width).coerceIn(0f, root.width.toFloat())
                                val cursorY = (indexTip.y() * root.height).coerceIn(0f, root.height.toFloat())
                                runOnUiThread {
                                    handCursor?.visibility = View.VISIBLE
                                    handCursor?.let { cursor ->
                                        val p = cursor.layoutParams as FrameLayout.LayoutParams
                                        p.leftMargin = (cursorX - dp(21)).toInt()
                                        p.topMargin = (cursorY - dp(21)).toInt()
                                        cursor.layoutParams = p
                                    }
                                    handStatus?.text = if (pinch) "PINCH • Click" else "Hand detected • Pinch to click"
                                    if (shouldClick) dispatchHandTap(cursorX, cursorY)
                                }
                            } else {
                                runOnUiThread {
                                    handCursor?.visibility = View.INVISIBLE
                                    handStatus?.text = if (count == 0) "Show one hand to the back camera" else "Finding fingertip…"
                                }
                            }
                        } catch (_: Exception) {
                            runOnUiThread { handStatus?.text = "Hand tracking is recovering…" }
                        } finally {
                            bitmap?.recycle()
                            image.close()
                        }
                    }
                    provider.unbindAll()
                    // Rear camera looks outward through a VR headset camera opening.
                    provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
                } catch (e: Exception) {
                    handStatus?.text = "Camera unavailable: " + (e.localizedMessage ?: "unknown error")
                }
            }, mainExecutor)
        } catch (e: Exception) {
            handStatus?.text = "Hand model could not start: " + (e.localizedMessage ?: "unknown error")
        }
    }

    private fun dispatchHandTap(x: Float, y: Float) {
        val now = android.os.SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(now, now + 45, MotionEvent.ACTION_UP, x, y, 0)
        root.dispatchTouchEvent(down)
        root.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    private fun stopHandTracking() {
        try { ProcessCameraProvider.getInstance(this).get().unbindAll() } catch (_: Exception) { }
        handExecutor?.shutdownNow(); handExecutor = null
        handLandmarker?.close(); handLandmarker = null
        wasPinching = false
        handCursor?.visibility = View.INVISIBLE
        handControlPanel?.let { root.removeView(it) }
        handControlPanel = null
        handStatus = null
        sceneMotionEstimator.reset()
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