package com.example.mytime.ui.theme

import android.opengl.GLES20 as GL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

// Float32 port of Atmosphere src/noise.ts. See assets/atmosphere/LICENSE.txt.
internal fun noiseTexel(x: Int, y: Int): Byte {
    val a = (x * 0.1031f) % 1f
    val b = (y * 0.1031f) % 1f
    val d = a * (b + 33.33f) + b * (a + 33.33f) + a * (a + 33.33f)
    return ((((a + d) + (b + d)) * (a + d) % 1f) * 255f).roundToInt().toByte()
}

/** All objects belong to the weather renderer's private EGL context and die with it. */
internal class AtmosphereSky(source: String, link: (String, String) -> Int) {
    private val sky = link(QUAD, source)
    private val upscale = link(QUAD, COPY)
    private val climate = GL.glGetUniformLocation(sky, "climate")
    private val scene = GL.glGetUniformLocation(sky, "scene")
    private val fall = GL.glGetUniformLocation(sky, "fall")
    private val optics = GL.glGetUniformLocation(sky, "optics")
    private var previousTime = 0f
    private var cloudTime = 0f
    private var cloudOffset = 0f
    private val drift = GL.glGetUniformLocation(sky, "windDrift")
    private var snowTravel = 0f
    private val textures = IntArray(2)
    private val framebuffer = IntArray(1)
    private var bufferWidth = 0
    private var bufferHeight = 0
    private val triangle = ByteBuffer.allocateDirect(24).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f))
        position(0)
    }

    init {
        GL.glGenTextures(2, textures, 0)
        GL.glGenFramebuffers(1, framebuffer, 0)
        for (id in textures) {
            GL.glBindTexture(GL.GL_TEXTURE_2D, id)
            val wrap = if (id == textures[0]) GL.GL_REPEAT else GL.GL_CLAMP_TO_EDGE
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, wrap)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, wrap)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        }
        val noise = ByteBuffer.allocateDirect(256 * 256)
        for (y in 0..255) for (x in 0..255) noise.put(noiseTexel(x, y))
        noise.position(0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, textures[0])
        GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_LUMINANCE, 256, 256, 0, GL.GL_LUMINANCE, GL.GL_UNSIGNED_BYTE, noise)
        check(GL.glGetError() == GL.GL_NO_ERROR) { "Weather noise texture initialization failed" }
    }

    fun draw(width: Int, height: Int, seconds: Float, conditions: SkyConditions, sun: SunPosition) {
        val resolution = when {
            conditions.snow > 0f -> 800f
            conditions.rain > 0f -> 960f
            else -> 480f
        }
        val scale = minOf(1f, resolution / maxOf(width, height))
        val w = (width * scale).roundToInt().coerceAtLeast(1)
        val h = (height * scale).roundToInt().coerceAtLeast(1)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, framebuffer[0])
        if (w != bufferWidth || h != bufferHeight) {
            GL.glBindTexture(GL.GL_TEXTURE_2D, textures[1])
            GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA, w, h, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null)
            GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, textures[1], 0)
            check(GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE)
            bufferWidth = w
            bufferHeight = h
        }
        GL.glDisable(GL.GL_BLEND)
        GL.glEnableVertexAttribArray(0)
        GL.glVertexAttribPointer(0, 2, GL.GL_FLOAT, false, 0, triangle)
        GL.glViewport(0, 0, w, h)
        GL.glUseProgram(sky)
        GL.glBindTexture(GL.GL_TEXTURE_2D, textures[0])
        val delta = (seconds - previousTime).coerceIn(0f, 1f)
        previousTime = seconds
        val strength = conditions.windAt(seconds)
        // Integrate displacement. A wind update must not move clouds retroactively.
        val travel = delta * (conditions.wind + 3f * (strength - conditions.strength))
        cloudTime += travel
        cloudOffset -= travel * conditions.direction * 0.025f
        GL.glUniform1f(drift, cloudOffset)
        GL.glUniform4f(climate, conditions.cover, conditions.gloom, cloudTime, conditions.fog)
        GL.glUniform4f(scene, width.toFloat() / height, seconds, sun.elevation, sun.x)
        GL.glUniform4f(fall, conditions.rain, conditions.snow, strength, conditions.direction)
        if (conditions.snow > 0f) {
            val speed = if (conditions.hail) 4.4f else hypot(1f, 3.4f * strength.pow(1.3f) * conditions.direction)
            snowTravel += delta * speed
        }
        GL.glUniform4f(optics, 0.88f / h, if (conditions.hail) 1f else 0f, conditions.thunder, snowTravel)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)

        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        GL.glViewport(0, 0, width, height)
        GL.glUseProgram(upscale)
        GL.glBindTexture(GL.GL_TEXTURE_2D, textures[1])
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)
    }

    private companion object {
        const val QUAD = """
            attribute vec2 position;
            varying highp vec2 uv;
            void main() {
                uv = position * 0.5 + 0.5;
                gl_Position = vec4(position, 0.0, 1.0);
            }
        """
        const val COPY = """
            precision mediump float;
            varying highp vec2 uv;
            uniform sampler2D skyTexture;
            void main() { gl_FragColor = texture2D(skyTexture, uv); }
        """
    }
}
