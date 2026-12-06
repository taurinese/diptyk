package dev.diptyk.launcher.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.Matrix
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.TextureHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemRegistry
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.sin

/**
 * Native Google Filament (Vulkan PBR) renderer for the single-row smoked-walnut 3D shelf.
 * Loads Blender-exported .glb assets, applies ACES Filmic grading, and smoothly animates poses.
 */
class FilamentShelfRenderer(
    private val context: Context,
    private val surfaceView: SurfaceView,
    private val controller: ShelfController,
    private val coverCache: CoverCache,
) {
    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var swapChain: SwapChain? = null
    private var uiHelper: UiHelper? = null
    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null
    private var materialProvider: MaterialProvider? = null

    private var shelfAsset: FilamentAsset? = null
    private val caseAssets = mutableListOf<FilamentAsset>()
    private val caseGameIds = mutableListOf<String>()
    private val coverTextures = mutableListOf<Texture>()
    private val lightEntities = mutableListOf<Int>()

    private var currentCamX = 0f
    private var currentCamZ = 0.62f
    private var isRunning = false
    private val tmpMatrix = FloatArray(16)

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning) return
            Choreographer.getInstance().postFrameCallback(this)
            renderFrame(frameTimeNanos)
        }
    }

    fun initialize() {
        if (engine != null) return
        Filament.init()
        Gltfio.init()

        val eng = runCatching { Engine.create(Engine.Backend.VULKAN) }
            .getOrElse { Engine.create(Engine.Backend.OPENGL) }
        engine = eng
        renderer = eng.createRenderer()
        scene = eng.createScene()
        view = eng.createView()
        val camEntity = EntityManager.get().create()
        camera = eng.createCamera(camEntity)

        scene?.skybox = Skybox.Builder()
            .color(0.024f, 0.027f, 0.039f, 1.0f)
            .build(eng)

        // Subtle neutral dark studio indirect light (3-band spherical harmonics)
        val bands = floatArrayOf(
            0.22f, 0.21f, 0.20f,
            0.06f, 0.05f, 0.04f,
            0.02f, 0.02f, 0.03f,
        )
        scene?.indirectLight = IndirectLight.Builder()
            .irradiance(1, bands)
            .intensity(18_000f)
            .build(eng)

        // ACES Filmic tone mapping matching our Blender Cycles look
        view?.colorGrading = ColorGrading.Builder()
            .toneMapping(ColorGrading.ToneMapping.ACES)
            .build(eng)

        view?.scene = scene
        view?.camera = camera

        setupStudioLights(eng)

        materialProvider = UbershaderProvider(eng)
        assetLoader = AssetLoader(eng, materialProvider!!, EntityManager.get())
        resourceLoader = ResourceLoader(eng)

        loadShelfGeometry()
        rebuildCases(controller.games)

        uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
            renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    swapChain?.let { eng.destroySwapChain(it) }
                    swapChain = eng.createSwapChain(surface)
                }

                override fun onDetachedFromSurface() {
                    swapChain?.let {
                        eng.destroySwapChain(it)
                        eng.flushAndWait()
                        swapChain = null
                    }
                }

                override fun onResized(width: Int, height: Int) {
                    view?.viewport = Viewport(0, 0, width, height)
                    val aspect = width.toDouble() / height.coerceAtLeast(1).toDouble()
                    camera?.setProjection(32.0, aspect, 0.05, 10.0, Camera.Fov.VERTICAL)
                }
            }
            attachTo(surfaceView)
        }
    }

    private fun setupStudioLights(eng: Engine) {
        val key = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.96f, 0.91f)
            .intensity(55_000f)
            .direction(-0.25f, -0.75f, -0.60f)
            .castShadows(true)
            .build(eng, key)
        scene?.addEntity(key)
        lightEntities.add(key)

        val warmBay = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.91f, 0.80f)
            .intensity(12_000f)
            .falloff(1.6f)
            .position(0f, 0.27f, 0.08f)
            .build(eng, warmBay)
        scene?.addEntity(warmBay)
        lightEntities.add(warmBay)
    }

    private fun loadShelfGeometry() {
        val loader = assetLoader ?: return
        val res = resourceLoader ?: return
        val bytes = runCatching { context.assets.open("models/shelf.glb").use { it.readBytes() } }.getOrNull()
            ?: return
        val asset = loader.createAsset(ByteBuffer.wrap(bytes)) ?: return
        res.loadResources(asset)
        asset.releaseSourceData()
        scene?.addEntities(asset.entities)
        shelfAsset = asset
    }

    fun rebuildCases(games: List<GameEntry>) {
        val eng = engine ?: return
        val loader = assetLoader ?: return
        val res = resourceLoader ?: return
        val sc = scene ?: return

        caseAssets.forEach { asset ->
            sc.removeEntities(asset.entities)
            loader.destroyAsset(asset)
        }
        caseAssets.clear()
        caseGameIds.clear()
        coverTextures.forEach { eng.destroyTexture(it) }
        coverTextures.clear()

        games.forEach { game ->
            val fmt = SystemRegistry.specFor(game.systemId).caseFormat
            val bytes = runCatching { context.assets.open(fmt.modelAsset).use { it.readBytes() } }.getOrNull()
                ?: return@forEach
            val asset = loader.createAsset(ByteBuffer.wrap(bytes)) ?: return@forEach
            res.loadResources(asset)
            applyCoverTexture(eng, asset, game)
            asset.releaseSourceData()
            sc.addEntities(asset.entities)
            caseAssets.add(asset)
            caseGameIds.add(game.id)
        }
    }

    /**
     * Live-updates the cover texture of a visible 3D game case without rebuilding the Filament engine.
     */
    fun refreshCover(game: GameEntry) {
        val eng = engine ?: return
        val idx = caseGameIds.indexOf(game.id)
        if (idx < 0 || idx >= caseAssets.size) return
        applyCoverTexture(eng, caseAssets[idx], game)
    }

    private fun applyCoverTexture(eng: Engine, asset: FilamentAsset, game: GameEntry) {
        val file = coverCache.resolveLocalOnly(game)
        val bmp = if (file != null) {
            BitmapFactory.decodeFile(file.absolutePath) ?: FallbackCoverGenerator.generate(game)
        } else {
            FallbackCoverGenerator.generate(game)
        }
        val tex = Texture.Builder()
            .width(bmp.width)
            .height(bmp.height)
            .levels(1)
            .format(Texture.InternalFormat.SRGB8_A8)
            .build(eng)
        TextureHelper.setBitmap(eng, tex, 0, bmp)
        bmp.recycle()
        coverTextures.add(tex)

        val sampler = TextureSampler(
            TextureSampler.MinFilter.LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.CLAMP_TO_EDGE,
        )
        asset.instance.materialInstances.forEach { mi ->
            if (mi.name.contains("CoverArtwork", ignoreCase = true)) {
                runCatching { mi.setParameter("baseColorIndex", 0) }
                runCatching { mi.setParameter("baseColorFactor", 1.0f, 1.0f, 1.0f, 1.0f) }
                runCatching { mi.setParameter("baseColorMap", tex, sampler) }
            }
        }
    }

    fun resume() {
        if (isRunning) return
        isRunning = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    fun pause() {
        isRunning = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    private fun renderFrame(frameTimeNanos: Long) {
        val eng = engine ?: return
        val sc = swapChain ?: return
        val r = renderer ?: return
        val v = view ?: return

        currentCamX += (controller.targetCameraX - currentCamX) * 0.14f
        val targetZ = if (controller.isInspecting) 0.56f else 0.63f
        currentCamZ += (targetZ - currentCamZ) * 0.14f

        // Slightly lower lookAt Y so the 3D boxart sits higher in the frame,
        // leaving clean space directly underneath for the centered game title.
        camera?.lookAt(
            currentCamX.toDouble(), 0.112, currentCamZ.toDouble(),
            currentCamX.toDouble(), 0.072, 0.0,
            0.0, 1.0, 0.0,
        )

        val tm = eng.transformManager
        caseAssets.forEachIndexed { idx, asset ->
            if (idx >= controller.games.size) return@forEachIndexed
            val pose = controller.poseFor(idx)
            buildTransform(tmpMatrix, pose)
            val inst = tm.getInstance(asset.root)
            if (inst != 0) tm.setTransform(inst, tmpMatrix)
        }

        if (r.beginFrame(sc, frameTimeNanos)) {
            r.render(v)
            r.endFrame()
        }
    }

    private fun buildTransform(out: FloatArray, pose: ShelfPose) {
        Matrix.setIdentityM(out, 0)
        Matrix.translateM(out, 0, pose.x, pose.y, pose.z)
        Matrix.rotateM(out, 0, Math.toDegrees(pose.rotY.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.rotateM(out, 0, Math.toDegrees(pose.rotX.toDouble()).toFloat(), 1f, 0f, 0f)
    }

    fun destroy() {
        pause()
        uiHelper?.detach()
        uiHelper = null
        val eng = engine ?: return
        val loader = assetLoader
        caseAssets.forEach { asset ->
            scene?.removeEntities(asset.entities)
            loader?.destroyAsset(asset)
        }
        caseAssets.clear()
        shelfAsset?.let {
            scene?.removeEntities(it.entities)
            loader?.destroyAsset(it)
        }
        shelfAsset = null
        coverTextures.forEach { eng.destroyTexture(it) }
        coverTextures.clear()
        resourceLoader?.destroy()
        assetLoader?.destroy()
        materialProvider?.destroyMaterials()
        materialProvider?.destroy()
        lightEntities.forEach {
            scene?.removeEntity(it)
            eng.destroyEntity(it)
        }
        lightEntities.clear()
        view?.let { eng.destroyView(it) }
        scene?.let { eng.destroyScene(it) }
        renderer?.let { eng.destroyRenderer(it) }
        camera?.let { eng.destroyCameraComponent(it.entity) }
        swapChain?.let { eng.destroySwapChain(it) }
        eng.destroy()
        engine = null
    }
}
