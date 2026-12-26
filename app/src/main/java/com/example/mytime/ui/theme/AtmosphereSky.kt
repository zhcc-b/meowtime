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
    private val climate = GL.glGetUniformLocation(sky, "climate")
    private val scene = GL.glGetUniformLocation(sky, "scene")
    private val fall = GL.glGetUniformLocation(sky, "fall")
    private val optics = GL.glGetUniformLocation(sky, "optics")
    private var previousTime = 0f
    private var cloudTime = 0f
    private var cloudOffset = 0f
    private val drift = GL.glGetUniformLocation(sky, "windDrift")
    private var snowTravel = 0f
    private val texture = IntArray(1)
    private val triangle = ByteBuffer.allocateDirect(24).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f))
        position(0)
    }

    init {
        GL.glGenTextures(1, texture, 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, texture[0])
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_REPEAT)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_REPEAT)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        val noise = ByteBuffer.allocateDirect(256 * 256)
        for (y in 0..255) for (x in 0..255) noise.put(noiseTexel(x, y))
        noise.position(0)
        GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_LUMINANCE, 256, 256, 0, GL.GL_LUMINANCE, GL.GL_UNSIGNED_BYTE, noise)
        check(GL.glGetError() == GL.GL_NO_ERROR) { "Weather noise texture initialization failed" }
    }

    fun draw(width: Int, height: Int, seconds: Float, conditions: SkyConditions, sun: SunPosition) {
        GL.glDisable(GL.GL_BLEND)
        GL.glEnableVertexAttribArray(0)
        GL.glVertexAttribPointer(0, 2, GL.GL_FLOAT, false, 0, triangle)
        GL.glViewport(0, 0, width, height)
        GL.glUseProgram(sky)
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
        GL.glUniform4f(optics, 0.88f / height, if (conditions.hail) 1f else 0f, conditions.thunder, snowTravel)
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
    }
}
