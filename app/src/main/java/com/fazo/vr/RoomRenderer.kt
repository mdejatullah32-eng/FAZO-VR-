package com.fazo.vr

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class RoomRenderer : GLSurfaceView.Renderer {
    @Volatile private var sensorYaw = 0f
    @Volatile private var sensorPitch = 0f
    @Volatile private var dragYaw = 0f
    @Volatile private var dragPitch = 0f
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)
    private lateinit var vertices: FloatBuffer
    private lateinit var colors: FloatBuffer
    private var program = 0
    private var posHandle = 0
    private var colorHandle = 0
    private var mvpHandle = 0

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
        GLES20.glViewport(0, 0, width, height.coerceAtLeast(1))
        Matrix.perspectiveM(projection, 0, 72f, width.toFloat() / height.coerceAtLeast(1), 0.1f, 30f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)
        val yaw = sensorYaw + dragYaw
        val pitch = (sensorPitch + dragPitch).coerceIn(-1.1f, 1.1f)
        Matrix.setLookAtM(view, 0, 0f, 0f, 0f,
            kotlin.math.sin(yaw), kotlin.math.sin(pitch), -kotlin.math.cos(yaw), 0f, 1f, 0f)
        Matrix.setIdentityM(model, 0)
        Matrix.multiplyMM(mvp, 0, view, 0, model, 0)
        Matrix.multiplyMM(mvp, 0, projection, 0, mvp, 0)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvp, 0)
        vertices.position(0); colors.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glEnableVertexAttribArray(colorHandle)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, vertices)
        GLES20.glVertexAttribPointer(colorHandle, 4, GLES20.GL_FLOAT, false, 0, colors)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(colorHandle)
    }

    fun setSensorOrientation(yaw: Float, pitch: Float) { sensorYaw = -yaw; sensorPitch = pitch }
    fun drag(dx: Float, dy: Float) {
        dragYaw -= dx * 0.004f
        dragPitch = (dragPitch - dy * 0.004f).coerceIn(-1.1f, 1.1f)
    }

    private fun buildRoom() {
        val p = floatArrayOf(
            -5f,-3f,-6f, 5f,-3f,-6f, 5f,3f,-6f, -5f,-3f,-6f, 5f,3f,-6f, -5f,3f,-6f,
            5f,-3f,4f, -5f,-3f,4f, -5f,3f,4f, 5f,-3f,4f, -5f,3f,4f, 5f,3f,4f,
            -5f,-3f,4f, -5f,-3f,-6f, -5f,3f,-6f, -5f,-3f,4f, -5f,3f,-6f, -5f,3f,4f,
            5f,-3f,-6f, 5f,-3f,4f, 5f,3f,4f, 5f,-3f,-6f, 5f,3f,4f, 5f,3f,-6f,
            -5f,-3f,4f, 5f,-3f,4f, 5f,-3f,-6f, -5f,-3f,4f, 5f,-3f,-6f, -5f,-3f,-6f,
            -5f,3f,-6f, 5f,3f,-6f, 5f,3f,4f, -5f,3f,-6f, 5f,3f,4f, -5f,3f,4f
        )
        val face = arrayOf(
            floatArrayOf(.08f,.18f,.34f,1f), floatArrayOf(.05f,.10f,.20f,1f),
            floatArrayOf(.08f,.24f,.30f,1f), floatArrayOf(.12f,.14f,.30f,1f),
            floatArrayOf(.035f,.055f,.09f,1f), floatArrayOf(.025f,.035f,.075f,1f)
        )
        val c = FloatArray(36 * 4)
        for (f in 0..5) for (v in 0..5) for (k in 0..3) c[(f * 6 + v) * 4 + k] = face[f][k]
        vertices = ByteBuffer.allocateDirect(p.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(p).also { it.position(0) }
        colors = ByteBuffer.allocateDirect(c.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(c).also { it.position(0) }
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
        GLES20.glAttachShader(result, vertex); GLES20.glAttachShader(result, fragment)
        GLES20.glLinkProgram(result)
        val status = IntArray(1)
        GLES20.glGetProgramiv(result, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(result) }
        GLES20.glDeleteShader(vertex); GLES20.glDeleteShader(fragment)
        return result
    }
}
