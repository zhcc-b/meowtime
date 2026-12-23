package com.example.mytime.cat

import android.content.Context
import android.graphics.PointF
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.Animator
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class CatModel(private val context: Context, private val engine: Engine) {
    fun load(scn: Scene, loader: AssetLoader, resLoader: ResourceLoader, rules: CatBehavior) {
        val tm = engine.transformManager

        val definitions = listOf(
            Triple("vuena.glb", "vuena", floatArrayOf(1f, 1f, 1f, 1f))
        )

        definitions.forEachIndexed { index, (fileName, name, tint) ->
            val asset = loadGlbAsset("models/$fileName", loader, resLoader) ?: return@forEachIndexed
            val animator = requireNotNull(asset.instance?.animator)
            val clips = resolveClips(animator)
            tintAssetMaterials(asset, tint)
            scn.addEntities(asset.entities)

            val carrierEntity = EntityManager.get().create()
            tm.create(carrierEntity)
            val carrierInst = tm.getInstance(carrierEntity)

            val transformTargets = asset.entities.filter { tm.hasComponent(it) }.toIntArray()
            val preferredRoot = asset.root
            val anchorEntity = if (transformTargets.contains(preferredRoot)) {
                preferredRoot
            } else {
                transformTargets.firstOrNull() ?: preferredRoot
            }

            // Preserve model / skin hierarchy. Only parent the scene root to our carrier.
            val rootInst = tm.getInstance(asset.root)
            if (rootInst != 0) {
                tm.setParent(rootInst, carrierInst)
            }

            val box = asset.boundingBox
            val center = box.center
            val halfExtent = box.halfExtent
            val modelScale = 1.47f // Leave clearance between the ears and the flip clock.
            val start = rules.initialPoint(index)
            rules.cats += CatActor(
                name = name,
                asset = asset,
                animator = animator,
                clips = clips,
                tint = tint,
                carrierEntity = carrierEntity,
                anchorEntity = anchorEntity,
                transformTargets = transformTargets,
                modelCenterX = center[0],
                modelCenterY = center[1],
                modelCenterZ = center[2],
                modelHalfY = halfExtent[1],
                modelScale = modelScale,
                modelYawOffsetDeg = 90f,
                yawDeg = -50f,
                positionPx = PointF(start.x, start.y),
                targetPx = PointF(start.x, start.y),
                laneYPx = start.y,
                idleTargetDurationSec = rules.randomIdleTargetSec()
            )
        }
    }

    private fun loadGlbAsset(path: String, loader: AssetLoader, resLoader: ResourceLoader): FilamentAsset? {
        val bytes = runCatching { context.assets.open(path).use { it.readBytes() } }.getOrNull() ?: return null
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buffer.put(bytes).flip()
        val asset = loader.createAsset(buffer) ?: return null
        resLoader.loadResources(asset)
        asset.releaseSourceData()
        return asset
    }

    private fun tintAssetMaterials(asset: FilamentAsset, tint: FloatArray) {
        val eng = engine
        val rm = eng.renderableManager
        asset.entities.forEach { entity ->
            if (!rm.hasComponent(entity)) return@forEach
            val inst = rm.getInstance(entity)
            rm.setCulling(inst, false)
            val primCount = rm.getPrimitiveCount(inst)
            for (i in 0 until primCount) {
                val material = rm.getMaterialInstanceAt(inst, i)
                setBaseColor(material, tint)
            }
        }
    }

    private fun setBaseColor(material: MaterialInstance, tint: FloatArray) {
        // Blend tint toward white so source texture remains visible.
        val blended = floatArrayOf(
            0.7f + tint[0] * 0.3f,
            0.7f + tint[1] * 0.3f,
            0.7f + tint[2] * 0.3f,
            1f
        )
        runCatching { material.setParameter("baseColorFactor", blended[0], blended[1], blended[2], blended[3]) }
        runCatching { material.setParameter("emissiveFactor", 0.61f, 0.64f, 0.69f) }
        runCatching { material.setParameter("metallicFactor", 0f) }
        runCatching { material.setParameter("roughnessFactor", 0.92f) }
    }

    private fun resolveClips(rig: Animator): ClipSet {
        val clips = (0 until rig.animationCount).associateBy { rig.getAnimationName(it) }
        return ClipSet(
            idle = clips.getValue("idle"),
            walking = clips.getValue("walk"),
            run = clips.getValue("run"),
            activities = CatActivity.entries.associateWith { clips.getValue(it.track) },
            react = clips.getValue("headbutt"),
            look = clips.getValue("idle_alt"),
            sleep = clips.getValue("sleep"),
            blink = clips.getValue("blink")
        )
    }

}
