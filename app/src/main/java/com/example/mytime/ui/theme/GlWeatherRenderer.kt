package com.example.mytime.ui.theme

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20 as GL

/** EGL producer for a weather TextureView. All calls are confined to the UI thread. */
internal class GlWeatherRenderer(val target: SurfaceTexture, source: String) : AutoCloseable {
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context = EGL14.EGL_NO_CONTEXT
    private var surface = EGL14.EGL_NO_SURFACE
    private lateinit var sky: AtmosphereSky
    private var initialized = false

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
            }
        } catch (failure: RuntimeException) {
            close()
            throw IllegalStateException("Unable to start weather EGL renderer", failure)
        }
    }

    fun draw(width: Int, height: Int, seconds: Float, conditions: SkyConditions, elevation: Float) {
        if (width <= 0 || height <= 0) return
        bound {
            sky.draw(width, height, seconds, conditions, elevation)
            check(EGL14.eglSwapBuffers(display, surface)) { "Weather EGL swap failed" }
        }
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
}
