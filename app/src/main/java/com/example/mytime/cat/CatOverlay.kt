package com.example.mytime.cat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.ThemePreset
import java.util.Calendar

@Composable
internal fun FilamentCatOverlay(
    attention: CatAttention,
    enabled: Boolean,
    weather: ParticleWeather,
    theme: ThemePreset,
    forbiddenRect: RectF,
    modifier: Modifier = Modifier
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            CatOverlayView(context, attention).apply {
                setCatsEnabled(enabled)
                setWeather(weather)
                setTheme(theme)
                setForbiddenRect(forbiddenRect)
            }
        },
        update = { view ->
            view.setCatsEnabled(enabled)
            view.setWeather(weather)
            view.setTheme(theme)
            view.setForbiddenRect(forbiddenRect)
        }
    )
}

internal class CatOverlayView(context: Context, attention: CatAttention) : FrameLayout(context) {
    private val textureView = AccessibleTextureView(context)
    private val renderer = CatRenderer(context, attention)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isAttached = false
    private var isEnabledCats = true
    private var receiverRegistered = false
    private var loopRunning = false
    private var renderSurface: Surface? = null

    private val walkRunnables: List<Runnable> = List(1) { catIndex ->
        Runnable {
            renderer.behavior.requestWalk(catIndex)
            scheduleRandomWalk(catIndex)
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isAttached || !isEnabledCats || !loopRunning) return
            renderer.render(frameTimeNanos)
            textureView.translationX = renderer.catCenterPx - textureView.left - textureView.width * 0.5f
            // Do not wake for every display vsync.  On older devices this overlay otherwise
            // keeps the CPU/GPU busy even while the cats are resting.
            val delayMs = (renderer.behavior.targetFrameIntervalNs.get() / 1_000_000L)
                .coerceAtLeast(MIN_FRAME_DELAY_MS)
            Choreographer.getInstance().postFrameCallbackDelayed(this, delayMs)
        }
    }

    private val clockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_TIME_TICK -> {
                    renderer.behavior.triggerRandomReaction()
                    val minute = Calendar.getInstance().get(Calendar.MINUTE)
                    if (minute == 0 || minute == 30) {
                        renderer.behavior.triggerLookAtTimeBoth()
                    }
                }

                Intent.ACTION_TIME_CHANGED -> renderer.behavior.triggerLookAtTimeBoth()
            }
        }
    }

    init {
        setWillNotDraw(true)
        isClickable = false
        isFocusable = false
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        setupTextureView()
        addView(textureView, LayoutParams(1, 1, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val crop = catViewport(measuredWidth, measuredHeight)
        textureView.measure(
            MeasureSpec.makeMeasureSpec(crop.width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(crop.height, MeasureSpec.EXACTLY)
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        renderer.onSurfaceResized(w, h)
    }

    private fun setupTextureView() {
        textureView.isOpaque = false
        textureView.isClickable = false
        textureView.isFocusable = false
        textureView.isFocusableInTouchMode = false
        textureView.setOnTouchListener { view, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                view.performClick()
            }
            false
        }
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                releaseRenderSurface()
                renderSurface = Surface(surfaceTexture)
                renderer.attachSurface(renderSurface!!, this@CatOverlayView.width, this@CatOverlayView.height)
            }

            override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                renderer.onSurfaceResized(this@CatOverlayView.width, this@CatOverlayView.height)
            }

            override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                releaseRenderSurface()
                return true
            }

            override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
        }
    }

    fun setForbiddenRect(rect: RectF) {
        renderer.behavior.setForbiddenRect(rect)
    }

    fun setWeather(weather: ParticleWeather) {
        renderer.behavior.setWeather(weather)
    }

    fun setTheme(theme: ThemePreset) {
        renderer.behavior.setTheme(theme)
    }

    fun setCatsEnabled(enabled: Boolean) {
        isEnabledCats = enabled
        renderer.behavior.setCatsEnabled(enabled)
        visibility = if (enabled) VISIBLE else GONE
        if (isAttached) {
            if (enabled && windowVisibility == VISIBLE) startLoop() else stopLoop()
        }
    }

    private fun startLoop() {
        if (loopRunning) return
        loopRunning = true
        if (textureView.isAvailable && renderSurface == null) {
            val surfaceTexture = textureView.surfaceTexture
            if (surfaceTexture != null) {
                renderSurface = Surface(surfaceTexture)
                renderer.attachSurface(renderSurface!!, width, height)
            }
        }
        registerClockReceiver()
        Choreographer.getInstance().postFrameCallback(frameCallback)
        walkRunnables.forEachIndexed { index, _ -> scheduleRandomWalk(index) }
    }

    private fun stopLoop() {
        if (!loopRunning) return
        loopRunning = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        walkRunnables.forEach { mainHandler.removeCallbacks(it) }
        unregisterClockReceiver()
    }

    private fun scheduleRandomWalk(catIndex: Int) {
        if (!isAttached || !isEnabledCats) return
        val delayMs = renderer.behavior.nextWalkDelayMs()
        mainHandler.postDelayed(walkRunnables[catIndex], delayMs)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isAttached = true
        if (isEnabledCats && windowVisibility == VISIBLE) {
            startLoop()
        }
    }

    override fun onDetachedFromWindow() {
        isAttached = false
        stopLoop()
        releaseRenderSurface()
        renderer.destroy()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (!isAttached) return
        if (visibility == VISIBLE && isEnabledCats) startLoop() else stopLoop()
    }

    private fun releaseRenderSurface() {
        val surface = renderSurface ?: return
        renderer.detachSurface(surface)
        surface.release()
        renderSurface = null
    }

    private fun registerClockReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
        }
        context.registerReceiver(clockReceiver, filter)
        receiverRegistered = true
    }

    private fun unregisterClockReceiver() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(clockReceiver) }
        receiverRegistered = false
    }

    private companion object {
        const val MIN_FRAME_DELAY_MS = 16L
    }
}

private class AccessibleTextureView(context: Context) : TextureView(context) {
    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
