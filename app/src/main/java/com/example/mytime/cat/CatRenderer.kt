package com.example.mytime.cat

import android.content.Context
import android.view.Surface
import androidx.annotation.MainThread
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import kotlin.math.ceil

internal data class CatViewport(val width: Int, val height: Int)

// Retain the original viewport budget for both curled and extended poses.
// Allow room for animated limbs, turning and bobbing, plus the 2% ground margin.
// Keep the buffer size constant while walking to avoid reallocating the swap chain.
internal fun catViewport(width: Int, height: Int): CatViewport {
    val scale = if (height > width) 0.82 else 0.5
    val pixelsPerModelUnit = width * scale / 6.4
    return CatViewport(
        ceil(3.8 * pixelsPerModelUnit).toInt().coerceIn(1, width.coerceAtLeast(1)),
        ceil(2.8 * pixelsPerModelUnit + height * 0.02).toInt().coerceIn(1, height.coerceAtLeast(1))
    )
}

/** Filament engine and window operations are owned by the Android main thread. */
internal class CatRenderer(private val context: Context, private val attention: CatAttention) {
    private val lock = Any()
    val behavior = CatBehavior(attention)
    private val cats get() = behavior.cats
    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var swapChain: SwapChain? = null
    private var outputSurface: Surface? = null
    private var pendingSurface: Surface? = null
    private var lightEntity: Int = 0

    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null
    private var materialProvider: MaterialProvider? = null

    val catCenterPx: Float get() = cats.firstOrNull()?.positionPx?.x ?: 0f
    private var widthPx = 1
    private var heightPx = 1
    private var pendingWidthPx = 0
    private var pendingHeightPx = 0
    private var orthoHalfWidth = 3.2f
    private var orthoHalfHeight = 5.6f
    private var lastFrameNs = 0L
    private fun ensureEngine() {
        if (engine != null) return
        Utils.init()
        val eng = Engine.create()
        engine = eng

        renderer = eng.createRenderer()
        scene = eng.createScene()
        view = eng.createView()
        camera = eng.createCamera(EntityManager.get().create())

        val cam = camera ?: return
        val v = view ?: return
        val r = renderer ?: return
        v.camera = cam
        v.scene = scene
        v.blendMode = View.BlendMode.TRANSLUCENT
        v.isPostProcessingEnabled = false
        r.setClearOptions(Renderer.ClearOptions().apply {
            clear = true
            clearColor = floatArrayOf(0f, 0f, 0f, 0f)
        })

        val provider = UbershaderProvider(eng)
        materialProvider = provider
        assetLoader = AssetLoader(eng, provider, EntityManager.get())
        resourceLoader = ResourceLoader(eng)
        lightEntity = EntityManager.get().create().also { light ->
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1.0f, 0.98f, 0.95f)
                .intensity(57_000f)
                .direction(-0.22f, -0.65f, -1f)
                .castShadows(false)
                .build(eng, light)
            scene?.addEntity(light)
        }

        CatModel(context, eng).load(checkNotNull(scene), checkNotNull(assetLoader), checkNotNull(resourceLoader), behavior)
    }

    private fun updateCameraProjection(width: Int, height: Int) {
        widthPx = width.coerceAtLeast(1)
        heightPx = height.coerceAtLeast(1)

        val aspect = widthPx.toDouble() / heightPx.toDouble()
        orthoHalfWidth = 3.2f
        orthoHalfHeight = (orthoHalfWidth / aspect).toFloat()

        // Crop the original orthographic frustum, keeping the same pixels per world
        // unit and ground line. The parent moves the texture in screen coordinates.
        val crop = catViewport(widthPx, heightPx)
        val unitsPerPixel = 2.0 * orthoHalfWidth / widthPx
        val halfCropWidth = crop.width * unitsPerPixel / 2
        camera?.setProjection(
            Camera.Projection.ORTHO,
            -halfCropWidth,
            halfCropWidth,
            -orthoHalfHeight.toDouble(),
            crop.height * unitsPerPixel - orthoHalfHeight,
            0.1,
            25.0
        )
        camera?.lookAt(
            0.0, 0.0, 8.0,
            0.0, 0.0, 0.0,
            0.0, 1.0, 0.0
        )
        view?.viewport = Viewport(0, 0, crop.width, crop.height)
        behavior.resize(widthPx, heightPx)
    }

    @MainThread
    fun render(frameTimeNanos: Long) {
        ensureEngine()
        val eng = engine ?: return
        val r = renderer ?: return
        val v = view ?: return

        syncSurfaceAndSwapChain(eng)
        val chain = swapChain ?: return

        val nowNs = if (frameTimeNanos > 0L) frameTimeNanos else System.nanoTime()
        if (lastFrameNs == 0L) lastFrameNs = nowNs
        // The renderer intentionally runs below display refresh rate while idle.  Preserve
        // real elapsed time for behavior/animation updates, while capping long resume gaps.
        val dtSec = ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.25f)
        lastFrameNs = nowNs

        synchronized(lock) {
            behavior.updateCats(dtSec) { cat ->
                CatAnimator.applyAnimation(cat, eng, attention, behavior.forbiddenRect, widthPx, heightPx)
                CatAnimator.applyTransform(cat, eng, orthoHalfHeight, behavior)
            }
        }

        if (r.beginFrame(chain, nowNs)) {
            r.render(v)
            r.endFrame()
        }
    }

    @MainThread
    fun attachSurface(surface: Surface, width: Int, height: Int) {
        synchronized(lock) {
            pendingSurface = surface
            pendingWidthPx = width
            pendingHeightPx = height
        }
    }

    fun onSurfaceResized(width: Int, height: Int) {
        synchronized(lock) {
            pendingWidthPx = width
            pendingHeightPx = height
        }
    }

    @MainThread
    fun detachSurface(surface: Surface) {
        synchronized(lock) {
            if (pendingSurface === surface) pendingSurface = null
        }
        if (outputSurface !== surface) return
        val eng = engine
        swapChain?.let { chain ->
            checkNotNull(eng).destroySwapChain(chain)
            // Android can release the native window as soon as this callback returns.
            // Flushing here, rather than on the next frame, completes its ownership transfer.
            eng.flushAndWait()
        }
        swapChain = null
        outputSurface = null
        lastFrameNs = 0L
    }

    private fun syncSurfaceAndSwapChain(eng: Engine) {
        val nextSurface: Surface?
        val nextWidth: Int
        val nextHeight: Int
        synchronized(lock) {
            nextSurface = pendingSurface
            nextWidth = pendingWidthPx
            nextHeight = pendingHeightPx
        }

        if (nextWidth > 0 && nextHeight > 0 && (nextWidth != widthPx || nextHeight != heightPx)) {
            if (swapChain != null) eng.flushAndWait()
            updateCameraProjection(nextWidth, nextHeight)
        }

        if (nextSurface === outputSurface) return

        swapChain?.let {
            eng.destroySwapChain(it)
            swapChain = null
        }

        outputSurface = nextSurface
        if (nextSurface != null && nextSurface.isValid) {
            swapChain = eng.createSwapChain(nextSurface)
        }
    }

    @MainThread
    fun destroy() {
        val eng = engine ?: return
        val scn = scene
        cats.forEach { cat ->
            scn?.removeEntities(cat.asset.entities)
            assetLoader?.destroyAsset(cat.asset)
            runCatching {
                if (eng.transformManager.hasComponent(cat.carrierEntity)) {
                    eng.transformManager.destroy(cat.carrierEntity)
                }
            }
            EntityManager.get().destroy(cat.carrierEntity)
        }
        cats.clear()

        if (lightEntity != 0) {
            scn?.removeEntity(lightEntity)
            runCatching { eng.destroyEntity(lightEntity) }
            EntityManager.get().destroy(lightEntity)
            lightEntity = 0
        }

        resourceLoader?.destroy()
        assetLoader?.destroy()
        materialProvider?.destroyMaterials()
        materialProvider?.destroy()

        swapChain?.let { eng.destroySwapChain(it) }
        view?.let { eng.destroyView(it) }
        renderer?.let { eng.destroyRenderer(it) }
        scene?.let { eng.destroyScene(it) }
        camera?.let {
            eng.destroyCameraComponent(it.entity)
            EntityManager.get().destroy(it.entity)
        }

        eng.destroy()
        swapChain = null
        outputSurface = null
        pendingSurface = null
        camera = null
        view = null
        scene = null
        renderer = null
        assetLoader = null
        resourceLoader = null
        materialProvider = null
        engine = null
    }
}
