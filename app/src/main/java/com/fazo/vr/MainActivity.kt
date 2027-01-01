package com.fazo.vr

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity(), SensorEventListener {
    private lateinit var surface: GLSurfaceView
    private lateinit var renderer: RoomRenderer
    private lateinit var sensors: SensorManager
    private var rotationSensor: Sensor? = null
    private var lastX = 0f
    private var lastY = 0f
    private lateinit var modeButton: Button
    private lateinit var ipdLabel: TextView
    private var videoPlayer: MediaPlayer? = null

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
                    MotionEvent.ACTION_DOWN -> {
                        lastX = event.x
                        lastY = event.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        renderer.drag(event.x - lastX, event.y - lastY)
                        lastX = event.x
                        lastY = event.y
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                    else -> false
                }
            }
        }

        val root = FrameLayout(this)
        root.addView(surface, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setBackgroundColor(0xCC071521.toInt())
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        modeButton = controlButton("2D VIEW") {
            val enabled = !renderer.isStereoEnabled()
            renderer.setStereoEnabled(enabled)
            modeButton.text = if (enabled) "3D VR" else "2D VIEW"
        }
        controls.addView(controlButton("360 VIDEO") { choose360Video() })
        controls.addView(controlButton("PAUSE") { videoPlayer?.let { if (it.isPlaying) it.pause() else it.start() } })
        controls.addView(controlButton("STOP") { stopVideo() })
        controls.addView(modeButton)
        controls.addView(controlButton("RECENTER") { renderer.recenter() })
        controls.addView(controlButton("RESET") { renderer.resetView() })
        panel.addView(controls)

        val calibration = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(3), dp(4), 0)
        }
        ipdLabel = TextView(this).apply {
            text = "IPD 64 mm"
            setTextColor(Color.WHITE)
            textSize = 11f
        }
        calibration.addView(ipdLabel)
        val ipdSlider = SeekBar(this).apply {
            max = 30
            progress = 19
            contentDescription = "Headset lens distance calibration"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val mm = 45 + progress
                    renderer.setIpdMillimeters(mm)
                    ipdLabel.text = "IPD $mm mm"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        calibration.addView(ipdSlider, LinearLayout.LayoutParams(dp(150), dp(34)))
        panel.addView(calibration)

        val panelParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        )
        panelParams.topMargin = dp(8)
        root.addView(panel, panelParams)

        val hint = TextView(this).apply {
            text = "Move phone, drag screen or use a connected gamepad"
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setBackgroundColor(0x99071521.toInt())
            gravity = Gravity.CENTER
        }
        val hintParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        )
        hintParams.bottomMargin = dp(12)
        root.addView(hint, hintParams)
        setContentView(root)

        sensors = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        rotationSensor = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    }

    private fun choose360Video() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "video/*" }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 3601)
    }
    @Deprecated("Legacy result callback for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 3601 || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
        stopVideo()
        renderer.requestVideoSurface { videoSurface ->
            runOnUiThread {
                try {
                    val player = MediaPlayer(); videoPlayer = player
                    player.setDataSource(this, uri); player.setSurface(videoSurface)
                    player.setOnPreparedListener { renderer.showVideo(true); it.start() }
                    player.setOnErrorListener { _, _, _ -> renderer.showVideo(false); stopVideo(); true }
                    player.prepareAsync()
                } catch (_: Exception) { renderer.showVideo(false); stopVideo() }
            }
        }
    }
    private fun stopVideo() {
        renderer.showVideo(false)
        videoPlayer?.let { p -> try { if (p.isPlaying) p.stop() } catch (_: IllegalStateException) { }; p.reset(); p.release() }
        videoPlayer = null
    }
    private fun controlButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 11f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(0xFF126A70.toInt())
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener { action() }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)
            )
            params.marginEnd = dp(5)
            layoutParams = params
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onResume() {
        super.onResume()
        hideSystemUi()
        surface.onResume()
        rotationSensor?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        sensors.unregisterListener(this)
        videoPlayer?.let { if (it.isPlaying) it.pause() }
        surface.onPause()
        super.onPause()
    }

    override fun onDestroy() { stopVideo(); super.onDestroy() }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_GAME_ROTATION_VECTOR &&
            event.sensor.type != Sensor.TYPE_ROTATION_VECTOR
        ) return
        val matrix = FloatArray(9)
        val orientation = FloatArray(3)
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        SensorManager.getOrientation(matrix, orientation)
        renderer.setSensorOrientation(orientation[0], orientation[1])
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK &&
            event.action == MotionEvent.ACTION_MOVE
        ) {
            val x = event.getAxisValue(MotionEvent.AXIS_X)
            val y = event.getAxisValue(MotionEvent.AXIS_Y)
            renderer.setGamepadLook(x, y)
            return true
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
        }
        return true
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }
}
