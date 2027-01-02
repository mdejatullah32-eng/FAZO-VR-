package com.fazo.vr

import android.os.Bundle
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import java.util.Locale
import android.view.View
import android.view.Gravity
import android.os.Message
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity

/** Three.js powered spatial home. Native Android remains responsible for OS integration. */
class Fazo3DActivity : ComponentActivity(), SensorEventListener {
    private lateinit var sensorManager: SensorManager
    private var orientationSensor: Sensor? = null
    private lateinit var root: FrameLayout
    private val popupWindows = mutableListOf<View>()
    private lateinit var web: WebView

    @Suppress("SetJavaScriptEnabled", "SetWebViewJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
        web = WebView(this).apply {
            setBackgroundColor(android.graphics.Color.rgb(7, 17, 30))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.setSupportMultipleWindows(true)
            webViewClient = WebViewClient()
            webChromeClient = popupChromeClient()
            loadUrl("file:///android_asset/fazo3d/index.html")
        }
        root = FrameLayout(this)
        root.addView(web, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        orientationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    }

    private fun popupChromeClient(): WebChromeClient {
        return object : WebChromeClient() {
        override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
            val popup = WebView(this@Fazo3DActivity).apply {
                setBackgroundColor(android.graphics.Color.rgb(7, 17, 30))
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.javaScriptCanOpenWindowsAutomatically = true
                settings.setSupportMultipleWindows(true)
                webViewClient = WebViewClient()
                webChromeClient = popupChromeClient()
            }
            val card = LinearLayout(this@Fazo3DActivity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(android.graphics.Color.rgb(9, 25, 39))
                elevation = 24f
            }
            val bar = LinearLayout(this@Fazo3DActivity).apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(android.graphics.Color.rgb(18, 83, 103)) }
            bar.addView(TextView(this@Fazo3DActivity).apply { text = "FAZO • App Window"; setTextColor(-1); textSize = 14f; setPadding(14, 8, 8, 8) }, LinearLayout.LayoutParams(0, 44, 1f))
            bar.addView(Button(this@Fazo3DActivity).apply { text = "Close"; isAllCaps = false; setOnClickListener { popup.loadUrl("about:blank"); popup.destroy(); root.removeView(card); popupWindows.remove(card) } })
            card.addView(bar)
            card.addView(popup, LinearLayout.LayoutParams(-1, 0, 1f))
            val params = FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * .82f).toInt(), (resources.displayMetrics.heightPixels * .72f).toInt(), Gravity.CENTER)
            root.addView(card, params)
            popupWindows.add(card)
            transport.webView = popup
            resultMsg.sendToTarget()
            return true
        }
        }
    }

    override fun onResume() {
        super.onResume()
        orientationSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun onPause() {
        sensorManager.unregisterListener(this)
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_GAME_ROTATION_VECTOR && event.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return
        val matrix = FloatArray(9)
        val angles = FloatArray(3)
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        SensorManager.getOrientation(matrix, angles)
        val yaw = angles[0].toDouble()
        val pitch = angles[1].toDouble()
        popupWindows.toList().forEach { card ->
            (card as? LinearLayout)?.let { layout ->
                for (i in 1 until layout.childCount) (layout.getChildAt(i) as? WebView)?.let { it.loadUrl("about:blank"); it.destroy() }
            }
            root.removeView(card)
        }
        popupWindows.clear()
        if (::web.isInitialized) {
            val js = String.format(Locale.US, "window.fazoSetOrientation && window.fazoSetOrientation(%.6f,%.6f);", yaw, pitch)
            web.post { web.evaluateJavascript(js, null) }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::web.isInitialized) {
            web.loadUrl("about:blank")
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }
}