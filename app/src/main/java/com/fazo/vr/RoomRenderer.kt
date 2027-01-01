package com.fazo.vr

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.graphics.SurfaceTexture
import android.view.Surface
import android.opengl.GLES11Ext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI

class RoomRenderer : GLSurfaceView.Renderer {
    @Volatile private var sensorYaw = 0f
    @Volatile private var sensorPitch = 0f
    @Volatile private var dragYaw = 0f
    @Volatile private var dragPitch = 0f
    @Volatile private var gamepadYaw = 0f
    @Volatile private var gamepadPitch = 0f
    @Volatile private var cameraYaw = 0f
    @Volatile private var cameraPitch = 0f
    @Volatile private var yawOrigin = 0f
    @Volatile private var pitchOrigin = 0f
    @Volatile private var stereo = false
    @Volatile private var eyeSeparation = 0.064f

    private val view = FloatArray(16)
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)
    private lateinit var vertices: FloatBuffer
    private lateinit var colors: FloatBuffer
    private var vertexCount = 0
    private var videoTexture = 0
    private var videoProgram = 0
    private var videoSurfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null
    private var videoEnabled = false
    private var videoPosition: FloatBuffer? = null
    private var videoUv: FloatBuffer? = null
    private var videoCount = 0
    private var videoMvp = 0
    private var videoSampler = 0
    @Volatile private var surfaceCallback: ((Surface) -> Unit)? = null
    private var program = 0
    private var posHandle = 0
    private var colorHandle = 0
    private var mvpHandle = 0
    @Volatile private var viewportWidth = 1
    @Volatile private var viewportHeight = 1

    private val vertexShader = """
        uniform mat4 uMVP;
        attribute vec3 aPosition;
        attribute vec4 aColor;
        varying vec4 vColor;
        void main() { gl_Position = uMVP * vec4(aPosition, 1.0); vColor = aColor; }
    """
    private val fragmentShader = """
        precision mediump float;
        varying vec4 vColor;
        void main() { gl_FragColor = vColor; }
    """

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.012f, 0.02f, 0.05f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        program = linkProgram(vertexShader, fragmentShader)
        posHandle = GLES20.glGetAttribLocation(program, "aPosition")
        colorHandle = GLES20.glGetAttribLocation(program, "aColor")
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVP")
        buildRoom()
        initVideoSphere()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        if (videoEnabled) videoSurfaceTexture?.updateTexImage()
        if (stereo) {
            val half = (viewportWidth / 2).coerceAtLeast(1)
            val eyeOffset = eyeSeparation / 2f
            drawEye(0, 0, half, viewportHeight, -eyeOffset)
            drawEye(half, 0, half, viewportHeight, eyeOffset)
        } else {
            drawEye(0, 0, viewportWidth, viewportHeight, 0f)
        }
    }

    private fun drawEye(x: Int, y: Int, width: Int, height: Int, eyeOffset: Float) {
        GLES20.glViewport(x, y, width, height)
        val projection = FloatArray(16)
        Matrix.perspectiveM(projection, 0, 68f, width.toFloat() / height.coerceAtLeast(1), 0.1f, 30f)

        val yaw = sensorYaw - yawOrigin + dragYaw + gamepadYaw + cameraYaw
        val pitch = (sensorPitch - pitchOrigin + dragPitch + gamepadPitch + cameraPitch).coerceIn(-1.1f, 1.1f)
        val rightX = cos(yaw) * eyeOffset
        val rightZ = sin(yaw) * eyeOffset
        val dirX = sin(yaw)
        val dirY = sin(pitch)
        val dirZ = -cos(yaw)
        Matrix.setLookAtM(
            view, 0,
            rightX, 0f, rightZ,
            rightX + dirX, dirY, rightZ + dirZ,
            0f, 1f, 0f
        )
        Matrix.setIdentityM(model, 0)
        Matrix.multiplyMM(mvp, 0, view, 0, model, 0)
        Matrix.multiplyMM(mvp, 0, projection, 0, mvp, 0)
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvp, 0)
        vertices.position(0)
        colors.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glEnableVertexAttribArray(colorHandle)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, vertices)
        GLES20.glVertexAttribPointer(colorHandle, 4, GLES20.GL_FLOAT, false, 0, colors)
        if (videoEnabled) drawVideoSphere() else GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(colorHandle)
    }


    fun requestVideoSurface(callback: (Surface) -> Unit) { val surface = videoSurface; if (surface != null) callback(surface) else surfaceCallback = callback }
    fun showVideo(enabled: Boolean) { videoEnabled = enabled }
    private fun initVideoSphere() {
        val ids = IntArray(1); GLES20.glGenTextures(1, ids, 0); videoTexture = ids[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, videoTexture)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        videoSurfaceTexture = SurfaceTexture(videoTexture); videoSurface = Surface(videoSurfaceTexture)
        surfaceCallback?.invoke(videoSurface!!); surfaceCallback = null
        val vs = "uniform mat4 uMVP; attribute vec3 aPosition; attribute vec2 aUv; varying vec2 vUv; void main(){gl_Position=uMVP*vec4(aPosition,1.0);vUv=aUv;}"
        val fs = "#extension GL_OES_EGL_image_external : require\nprecision mediump float; uniform samplerExternalOES uVideo; varying vec2 vUv; void main(){gl_FragColor=texture2D(uVideo,vUv);}"
        videoProgram = linkProgram(vs, fs); videoMvp = GLES20.glGetUniformLocation(videoProgram,"uMVP"); videoSampler = GLES20.glGetUniformLocation(videoProgram,"uVideo")
        val p = ArrayList<Float>(); val uv = ArrayList<Float>(); val rows = 32; val cols = 64
        for (y in 0 until rows) { val a0=-PI/2+PI*y/rows; val a1=-PI/2+PI*(y+1)/rows
            for (x in 0 until cols) { val b0=2*PI*x/cols; val b1=2*PI*(x+1)/cols; val u0=x.toFloat()/cols; val u1=(x+1).toFloat()/cols; val v0=y.toFloat()/rows; val v1=(y+1).toFloat()/rows
                fun add(a:Double,b:Double,u:Float,v:Float) { val r=9.0; p.add((r*cos(a)*sin(b)).toFloat()); p.add((r*sin(a)).toFloat()); p.add((-r*cos(a)*cos(b)).toFloat()); uv.add(u); uv.add(v) }
                add(a0,b0,u0,v0); add(a1,b0,u0,v1); add(a1,b1,u1,v1); add(a0,b0,u0,v0); add(a1,b1,u1,v1); add(a0,b1,u1,v0)
            }
        }
        val pa=p.toFloatArray(); val ua=uv.toFloatArray(); videoCount=pa.size/3
        videoPosition=ByteBuffer.allocateDirect(pa.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(pa).also{it.position(0)}
        videoUv=ByteBuffer.allocateDirect(ua.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(ua).also{it.position(0)}
    }
    private fun drawVideoSphere() {
        val p=videoPosition ?: return; val uv=videoUv ?: return; GLES20.glUseProgram(videoProgram); GLES20.glUniformMatrix4fv(videoMvp,1,false,mvp,0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,videoTexture); GLES20.glUniform1i(videoSampler,0)
        val a=GLES20.glGetAttribLocation(videoProgram,"aPosition"); val b=GLES20.glGetAttribLocation(videoProgram,"aUv"); p.position(0); uv.position(0)
        GLES20.glEnableVertexAttribArray(a); GLES20.glEnableVertexAttribArray(b); GLES20.glVertexAttribPointer(a,3,GLES20.GL_FLOAT,false,0,p); GLES20.glVertexAttribPointer(b,2,GLES20.GL_FLOAT,false,0,uv)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,videoCount); GLES20.glDisableVertexAttribArray(a); GLES20.glDisableVertexAttribArray(b)
    }
    /** Low-rate rear-camera motion fallback for devices without a gyroscope. */
    fun addCameraMotion(pixelDx: Float, pixelDy: Float) {
        cameraYaw = (cameraYaw - pixelDx * 0.0035f).coerceIn(-1.25f, 1.25f)
        cameraPitch = (cameraPitch + pixelDy * 0.0030f).coerceIn(-0.8f, 0.8f)
    }

    fun setSensorOrientation(yaw: Float, pitch: Float) {
        sensorYaw = -yaw
        sensorPitch = pitch
    }

    fun drag(dx: Float, dy: Float) {
        dragYaw -= dx * 0.004f
        dragPitch = (dragPitch - dy * 0.004f).coerceIn(-1.1f, 1.1f)
    }

    fun setStereoEnabled(enabled: Boolean) { stereo = enabled }
    fun isStereoEnabled(): Boolean = stereo

    // IPD adjustment changes the virtual camera separation; it is not optical lens calibration.
    fun setIpdMillimeters(value: Int) {
        eyeSeparation = value.coerceIn(45, 75) / 1000f
    }

    fun setGamepadLook(x: Float, y: Float) {
        gamepadYaw = x.coerceIn(-1f, 1f) * 0.7f
        gamepadPitch = y.coerceIn(-1f, 1f) * 0.55f
    }

    fun nudgeGamepadLook(x: Float, y: Float) {
        gamepadYaw = (gamepadYaw + x).coerceIn(-0.7f, 0.7f)
        gamepadPitch = (gamepadPitch + y).coerceIn(-0.55f, 0.55f)
    }

    fun recenter() {
        yawOrigin = sensorYaw
        pitchOrigin = sensorPitch
        dragYaw = 0f
        dragPitch = 0f
        gamepadYaw = 0f
        gamepadPitch = 0f
        cameraYaw = 0f
        cameraPitch = 0f
    }

    fun resetView() {
        yawOrigin = 0f
        pitchOrigin = 0f
        dragYaw = 0f
        dragPitch = 0f
        gamepadYaw = 0f
        gamepadPitch = 0f
    }

    private fun buildRoom() {
        val positions = ArrayList<Float>()
        val colorData = ArrayList<Float>()
        fun quad(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, color: FloatArray) {
            val points = arrayOf(a, b, c, a, c, d)
            for (point in points) {
                positions.add(point[0]); positions.add(point[1]); positions.add(point[2])
                for (channel in 0..3) colorData.add(color[channel])
            }
        }
        fun box(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, color: FloatArray) {
            val a = floatArrayOf(x0,y0,z0); val b = floatArrayOf(x1,y0,z0)
            val c = floatArrayOf(x1,y1,z0); val d = floatArrayOf(x0,y1,z0)
            val e = floatArrayOf(x0,y0,z1); val f = floatArrayOf(x1,y0,z1)
            val g = floatArrayOf(x1,y1,z1); val h = floatArrayOf(x0,y1,z1)
            quad(a,b,c,d,color); quad(f,e,h,g,color); quad(e,a,d,h,color)
            quad(b,f,g,c,color); quad(d,c,g,h,color); quad(e,f,b,a,color)
        }
        val wall = floatArrayOf(.055f,.12f,.22f,1f)
        val floor = floatArrayOf(.025f,.045f,.075f,1f)
        val ceiling = floatArrayOf(.035f,.07f,.12f,1f)
        quad(floatArrayOf(-5f,-3f,-6f),floatArrayOf(5f,-3f,-6f),floatArrayOf(5f,3f,-6f),floatArrayOf(-5f,3f,-6f),wall)
        quad(floatArrayOf(5f,-3f,4f),floatArrayOf(-5f,-3f,4f),floatArrayOf(-5f,3f,4f),floatArrayOf(5f,3f,4f),wall)
        quad(floatArrayOf(-5f,-3f,4f),floatArrayOf(-5f,-3f,-6f),floatArrayOf(-5f,3f,-6f),floatArrayOf(-5f,3f,4f),wall)
        quad(floatArrayOf(5f,-3f,-6f),floatArrayOf(5f,-3f,4f),floatArrayOf(5f,3f,4f),floatArrayOf(5f,3f,-6f),wall)
        quad(floatArrayOf(-5f,-3f,4f),floatArrayOf(5f,-3f,4f),floatArrayOf(5f,-3f,-6f),floatArrayOf(-5f,-3f,-6f),floor)
        quad(floatArrayOf(-5f,3f,-6f),floatArrayOf(5f,3f,-6f),floatArrayOf(5f,3f,4f),floatArrayOf(-5f,3f,4f),ceiling)

        // Low-poly interactive-room props: platform, console, shelves, seating and light strips.
        box(-1.8f,-2.85f,-2.0f,1.8f,-2.65f,1.2f,floatArrayOf(.08f,.16f,.24f,1f))
        box(-1.25f,-2.55f,-1.25f,1.25f,-2.35f,.55f,floatArrayOf(.02f,.42f,.48f,1f))
        box(-1.6f,-1.2f,-4.9f,1.6f,-1.05f,-4.65f,floatArrayOf(.03f,.55f,.62f,1f))
        box(-1.35f,-1.05f,-4.75f,1.35f,.65f,-4.55f,floatArrayOf(.035f,.10f,.17f,1f))
        box(-1.1f,.72f,-4.82f,1.1f,.82f,-4.58f,floatArrayOf(.04f,.65f,.72f,1f))
        box(-4.6f,-2.7f,-1.0f,-4.35f,1.7f,2.8f,floatArrayOf(.02f,.38f,.46f,1f))
        box(4.35f,-2.7f,-1.0f,4.6f,1.7f,2.8f,floatArrayOf(.02f,.38f,.46f,1f))
        box(-3.7f,-2.95f,-2.0f,-2.2f,-2.0f,-.5f,floatArrayOf(.10f,.16f,.23f,1f))
        box(2.2f,-2.95f,-2.0f,3.7f,-2.0f,-.5f,floatArrayOf(.10f,.16f,.23f,1f))
        box(-3.7f,-2.05f,-1.9f,-2.2f,-1.85f,-.6f,floatArrayOf(.04f,.42f,.48f,1f))
        box(2.2f,-2.05f,-1.9f,3.7f,-1.85f,-.6f,floatArrayOf(.04f,.42f,.48f,1f))

        // Premium lounge details: neon ceiling rails, wall panels, display frames,
        // side consoles, floor inlays, speaker towers and ambient light accents.
        val cyan = floatArrayOf(.02f,.72f,.82f,1f)
        val blue = floatArrayOf(.04f,.20f,.38f,1f)
        val glass = floatArrayOf(.025f,.12f,.19f,1f)
        val silver = floatArrayOf(.22f,.32f,.40f,1f)
        val violet = floatArrayOf(.28f,.12f,.52f,1f)
        val warm = floatArrayOf(.82f,.42f,.12f,1f)
        // Ceiling light rails and recessed panels.
        box(-4.1f,2.78f,-4.8f,4.1f,2.88f,-4.65f,cyan)
        box(-4.1f,2.78f,2.8f,4.1f,2.88f,2.95f,cyan)
        box(-4.8f,2.72f,-3.8f,-4.65f,2.82f,2.8f,blue)
        box(4.65f,2.72f,-3.8f,4.8f,2.82f,2.8f,blue)
        box(-1.1f,2.72f,-3.8f,1.1f,2.82f,-1.7f,violet)
        box(-1.1f,2.72f,.2f,1.1f,2.82f,2.3f,violet)
        // Main wall display frame and side information panels.
        box(-2.05f,-1.45f,-4.42f,-1.92f,1.25f,-4.30f,cyan)
        box(1.92f,-1.45f,-4.42f,2.05f,1.25f,-4.30f,cyan)
        box(-2.05f,1.12f,-4.42f,2.05f,1.25f,-4.30f,blue)
        box(-3.95f,-.75f,-4.35f,-2.65f,.95f,-4.22f,glass)
        box(2.65f,-.75f,-4.35f,3.95f,.95f,-4.22f,glass)
        box(-3.82f,.72f,-4.20f,-2.78f,.80f,-4.12f,cyan)
        box(2.78f,.72f,-4.20f,3.82f,.80f,-4.12f,cyan)
        // Floor light strips create depth cues toward the central console.
        box(-4.35f,-2.96f,-3.8f,-4.22f,-2.90f,2.8f,cyan)
        box(4.22f,-2.96f,-3.8f,4.35f,-2.90f,2.8f,cyan)
        box(-3.8f,-2.96f,-4.25f,3.8f,-2.90f,-4.12f,blue)
        box(-3.8f,-2.96f,3.05f,3.8f,-2.90f,3.18f,blue)
        // Tall speaker towers with illuminated front strips.
        box(-4.0f,-2.55f,-4.0f,-3.25f,1.35f,-3.35f,silver)
        box(3.25f,-2.55f,-4.0f,4.0f,1.35f,-3.35f,silver)
        box(-3.82f,-1.8f,-3.28f,-3.72f,.9f,-3.18f,cyan)
        box(3.72f,-1.8f,-3.28f,3.82f,.9f,-3.18f,cyan)
        box(-3.85f,.98f,-3.25f,-3.45f,1.28f,-3.15f,violet)
        box(3.45f,.98f,-3.25f,3.85f,1.28f,-3.15f,violet)
        // Floating side consoles and seat armrests.
        box(-3.55f,-1.65f,.35f,-2.25f,-1.48f,1.55f,blue)
        box(2.25f,-1.65f,.35f,3.55f,-1.48f,1.55f,blue)
        box(-3.45f,-1.43f,.45f,-2.35f,-1.34f,1.45f,cyan)
        box(2.35f,-1.43f,.45f,3.45f,-1.34f,1.45f,cyan)
        box(-3.95f,-2.65f,-.25f,-3.78f,-2.55f,.65f,warm)
        box(3.78f,-2.65f,-.25f,3.95f,-2.55f,.65f,warm)
        // Decorative wall ribs and subtle architectural trims.
        for (i in 0..8) {
            val x = -4.0f + i * 1.0f
            box(x,-2.6f,3.72f,x+.055f,2.55f,3.78f,blue)
        }
        box(-4.8f,2.45f,-5.8f,4.8f,2.52f,-5.72f,silver)
        box(-4.8f,-2.52f,-5.8f,4.8f,-2.45f,-5.72f,blue)

        val p = positions.toFloatArray()
        val c = colorData.toFloatArray()
        vertexCount = p.size / 3
        vertices = ByteBuffer.allocateDirect(p.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().put(p).also { it.position(0) }
        colors = ByteBuffer.allocateDirect(c.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().put(c).also { it.position(0) }
    }

    private fun linkProgram(vs: String, fs: String): Int {
        fun compile(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            val status = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
            check(status[0] == GLES20.GL_TRUE) { GLES20.glGetShaderInfoLog(shader) }
            return shader
        }
        val vertex = compile(GLES20.GL_VERTEX_SHADER, vs)
        val fragment = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        val result = GLES20.glCreateProgram()
        GLES20.glAttachShader(result, vertex)
        GLES20.glAttachShader(result, fragment)
        GLES20.glLinkProgram(result)
        val status = IntArray(1)
        GLES20.glGetProgramiv(result, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(result) }
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        return result
    }
}
