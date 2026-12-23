package com.example.mytime.ui.theme

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20 as GL
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** EGL producer for a transparent TextureView. All calls are confined to the UI thread. */
internal class GlWeatherRenderer(val target: SurfaceTexture, source: String) : AutoCloseable {
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context = EGL14.EGL_NO_CONTEXT
    private var surface = EGL14.EGL_NO_SURFACE
    private lateinit var sky: AtmosphereSky
    private var program = 0
    private var viewportLocation = -1
    private val emitCapsule = ::addCapsule
    private var initialized = false
    private val vertices = ByteBuffer.allocateDirect(6 * 10 * 4 * 4096)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()

    init {
        try {
            val version = IntArray(2)
            check(EGL14.eglInitialize(display, version, 0, version, 1))
            initialized = true
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            val attrs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE
            )
            check(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) && count[0] == 1)
            val config = checkNotNull(configs[0])
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            check(context != EGL14.EGL_NO_CONTEXT)
            surface = EGL14.eglCreateWindowSurface(display, config, target, intArrayOf(EGL14.EGL_NONE), 0)
            check(surface != EGL14.EGL_NO_SURFACE)
            bound {
                sky = AtmosphereSky(source, ::link)
                program = link(VERTEX, FRAGMENT)
                viewportLocation = GL.glGetUniformLocation(program, "viewport")
                GL.glEnable(GL.GL_BLEND)
                GL.glBlendFunc(GL.GL_ONE, GL.GL_ONE_MINUS_SRC_ALPHA)
            }
        } catch (failure: RuntimeException) {
            close()
            throw IllegalStateException("Unable to start weather EGL renderer", failure)
        }
    }

    fun draw(
        width: Int, height: Int, seconds: Float, conditions: SkyConditions, elevation: Float, night: Boolean,
        emit: (Size, (Offset, Offset, Float, Color) -> Unit) -> Unit
    ) {
        if (width <= 0 || height <= 0) return
        vertices.clear()
        emit(Size(width.toFloat(), height.toFloat()), emitCapsule)
        val count = vertices.position() / 10
        bound {
            sky.draw(width, height, seconds, conditions, elevation, night)
            GL.glUseProgram(program)
            GL.glUniform2f(viewportLocation, width.toFloat(), height.toFloat())
            attribute(0, 2, 0)
            attribute(1, 4, 2)
            attribute(2, 4, 6)
            GL.glDrawArrays(GL.GL_TRIANGLES, 0, count)
            check(EGL14.eglSwapBuffers(display, surface)) { "Weather EGL swap failed" }
        }
    }

    private fun attribute(index: Int, length: Int, offset: Int) {
        vertices.position(offset)
        GL.glEnableVertexAttribArray(index)
        GL.glVertexAttribPointer(index, length, GL.GL_FLOAT, false, 40, vertices)
    }

    private fun addCapsule(start: Offset, end: Offset, radius: Float, color: Color) {
        check(vertices.remaining() >= 60) { "Weather geometry exceeded the batch capacity" }
        val delta = end - start
        val length = delta.getDistance()
        val axis = if (length > 0f) delta / length else Offset(1f, 0f)
        val normal = Offset(-axis.y, axis.x)
        val margin = radius + 1f
        fun vertex(x: Float, y: Float) {
            val point = start + axis * x + normal * y
            vertices.put(point.x).put(point.y).put(x).put(y).put(length).put(radius)
                .put(color.red).put(color.green).put(color.blue).put(color.alpha)
        }
        vertex(-margin, -margin)
        vertex(length + margin, -margin)
        vertex(-margin, margin)
        vertex(-margin, margin)
        vertex(length + margin, -margin)
        vertex(length + margin, margin)
    }

    private inline fun bound(draw: () -> Unit) {
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "Weather EGL bind failed" }
        try {
            draw()
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        }
    }

    override fun close() {
        if (!initialized) return
        initialized = false
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        EGL14.eglTerminate(display)
    }

    private fun link(vertex: String, fragment: String): Int {
        val id = GL.glCreateProgram()
        val vs = compile(GL.GL_VERTEX_SHADER, vertex)
        val fs = compile(GL.GL_FRAGMENT_SHADER, fragment)
        GL.glAttachShader(id, vs)
        GL.glAttachShader(id, fs)
        GL.glBindAttribLocation(id, 0, "position")
        GL.glBindAttribLocation(id, 1, "geometry")
        GL.glBindAttribLocation(id, 2, "ink")
        GL.glLinkProgram(id)
        GL.glDeleteShader(vs)
        GL.glDeleteShader(fs)
        val status = IntArray(1)
        GL.glGetProgramiv(id, GL.GL_LINK_STATUS, status, 0)
        check(status[0] == GL.GL_TRUE) { GL.glGetProgramInfoLog(id) }
        return id
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GL.glCreateShader(type)
        GL.glShaderSource(shader, source)
        GL.glCompileShader(shader)
        val status = IntArray(1)
        GL.glGetShaderiv(shader, GL.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GL.GL_TRUE) { GL.glGetShaderInfoLog(shader) }
        return shader
    }

    private companion object {
        const val VERTEX = """
            attribute vec2 position;
            attribute vec4 geometry;
            attribute vec4 ink;
            uniform vec2 viewport;
            varying vec4 capsule;
            varying vec4 tint;
            void main() {
                gl_Position = vec4(position / viewport * vec2(2.0, -2.0) + vec2(-1.0, 1.0), 0.0, 1.0);
                capsule = geometry;
                tint = ink;
            }
        """
        const val FRAGMENT = """
            precision mediump float;
            varying vec4 capsule;
            varying vec4 tint;
            void main() {
                vec2 nearest = vec2(clamp(capsule.x, 0.0, capsule.z), 0.0);
                float delta = length(capsule.xy - nearest) - capsule.w;
                float alpha = tint.a * (1.0 - smoothstep(-0.5, 0.5, delta));
                gl_FragColor = vec4(tint.rgb * alpha, alpha);
            }
        """
    }
}
