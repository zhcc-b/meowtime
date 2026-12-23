package com.example.mytime.ui.theme

import android.opengl.GLES20 as GL
import com.example.mytime.ui.ParticleWeather
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.roundToInt

internal data class SkyConditions(val cover: Float, val gloom: Float, val wind: Float, val fog: Float)

internal fun ParticleWeather.skyConditions(): SkyConditions = when (this) {
    ParticleWeather.SUNNY -> SkyConditions(0.10f, 0f, 0.56f, 0f)
    ParticleWeather.CLOUDY -> SkyConditions(0.54f, 0.10f, 0.85f, 0.05f)
    ParticleWeather.FOG -> SkyConditions(0.66f, 0.19f, 0.45f, 0.90f)
    ParticleWeather.RAIN -> SkyConditions(0.81f, 0.65f, 1.30f, 0.13f)
    ParticleWeather.SNOW -> SkyConditions(0.68f, 0.28f, 0.68f, 0.30f)
    ParticleWeather.HAIL -> SkyConditions(0.89f, 0.85f, 1.65f, 0.16f)
    ParticleWeather.WIND -> SkyConditions(0.43f, 0.13f, 2.60f, 0.04f)
    ParticleWeather.DRIZZLE -> SkyConditions(0.72f, 0.43f, 0.93f, 0.24f)
    ParticleWeather.BLIZZARD -> SkyConditions(0.94f, 0.57f, 2.30f, 0.71f)
}

// Stylized local solar arc. Manual weather retains a daytime sky even under the night theme.
internal fun skyElevation(hour: Float, night: Boolean, manual: Boolean): Float {
    if (night) return -0.4f
    val elevation = cos((hour - 12.0) * Math.PI / 12.0).toFloat()
    return if (manual && elevation < 0f) 0.77f else elevation
}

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

    fun draw(width: Int, height: Int, seconds: Float, conditions: SkyConditions, elevation: Float, night: Boolean) {
        val scale = minOf(1f, 480f / maxOf(width, height))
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
        GL.glDisableVertexAttribArray(1)
        GL.glDisableVertexAttribArray(2)
        GL.glEnableVertexAttribArray(0)
        GL.glVertexAttribPointer(0, 2, GL.GL_FLOAT, false, 0, triangle)
        GL.glViewport(0, 0, w, h)
        GL.glUseProgram(sky)
        GL.glBindTexture(GL.GL_TEXTURE_2D, textures[0])
        GL.glUniform4f(climate, conditions.cover, conditions.gloom, conditions.wind, conditions.fog)
        GL.glUniform4f(scene, width.toFloat() / height, seconds, elevation, if (night) 1f else 0f)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)

        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        GL.glViewport(0, 0, width, height)
        GL.glUseProgram(upscale)
        GL.glBindTexture(GL.GL_TEXTURE_2D, textures[1])
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)
        GL.glEnable(GL.GL_BLEND)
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
