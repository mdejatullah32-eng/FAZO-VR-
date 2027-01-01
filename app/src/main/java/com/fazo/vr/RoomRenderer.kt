package com.fazo.vr

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

class RoomRenderer : GLSurfaceView.Renderer {
    @Volatile private var sensorYaw = 0f
    @Volatile private var sensorPitch = 0f
    @Volatile private var dragYaw = 0f
    @Volatile private var dragPitch = 0f
    @Volatile private var gamepadYaw = 0f
    @Volatile private var gamepadPitch = 0f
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
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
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

        val yaw = sensorYaw - yawOrigin + dragYaw + gamepadYaw
        val pitch = (sensorPitch - pitchOrigin + dragPitch + gamepadPitch).coerceIn(-1.1f, 1.1f)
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
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(colorHandle)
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
