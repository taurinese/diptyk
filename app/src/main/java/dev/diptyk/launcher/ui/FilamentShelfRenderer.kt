package dev.diptyk.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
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
import com.google.android.filament.gltfio.FilamentInstance
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.GameEntry
import kotlinx.coroutines.Job
import java.nio.ByteBuffer
import kotlin.math.abs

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
    private class CaseModel(val asset: FilamentAsset, val free: ArrayDeque<FilamentInstance>)
    private class Case(val model: CaseModel, val instance: FilamentInstance) {
        var request: Job? = null
        var texture: Texture? = null
        var game: GameEntry? = null
    }

    private val models = mutableMapOf<String, CaseModel>()
    private val cases = ShelfWindow(::acquireCase, ::releaseCase, ::bindCase)
    private var lastSelection = -1
    private var covers: ShelfCoverLoader? = null
    private val uploadHandler = Handler(Looper.getMainLooper())
    private var placeholder: Texture? = null
    private val frames = ShelfFrameState()
    private val sampler by lazy {
        TextureSampler(
            TextureSampler.MinFilter.LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.CLAMP_TO_EDGE,
        )
    }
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

        covers = ShelfCoverLoader(coverCache)
        placeholder = uploadTexture(eng, Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFF181B24.toInt())
        })
        loadShelfGeometry()
        rebuildCases(controller.games)

        uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
            renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    swapChain?.let { eng.destroySwapChain(it) }
                    swapChain = eng.createSwapChain(surface)
                    frames.invalidate()
                }

                override fun onDetachedFromSurface() {
                    swapChain?.let {
                        eng.destroySwapChain(it)
                        eng.flushAndWait()
                        swapChain = null
                    }
                }

                override fun onResized(width: Int, height: Int) {
                    frames.invalidate()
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
        if (engine == null) return
        lastSelection = controller.selectedIndex
        cases.update(games, lastSelection)
        frames.invalidate()
    }

    fun refreshCover(game: GameEntry) = cases.refresh(game)

    // One shared mesh per GLB. The nine instances have independent materials and transforms.
    private fun loadModel(path: String): CaseModel? {
        val loader = assetLoader ?: return null
        val res = resourceLoader ?: return null
        val bytes = runCatching { context.assets.open(path).use { it.readBytes() } }.getOrNull()
            ?: return null
        val instances = arrayOfNulls<FilamentInstance>(ShelfWindow.CAPACITY)
        val asset = loader.createInstancedAsset(ByteBuffer.wrap(bytes), instances) ?: return null
        return try {
            res.loadResources(asset)
            asset.releaseSourceData()
            CaseModel(asset, ArrayDeque(instances.requireNoNulls().asList()))
        } catch (_: RuntimeException) {
            loader.destroyAsset(asset)
            null
        }
    }

    private fun acquireCase(path: String): Case? {
        val model = models.getOrPut(path) { loadModel(path) ?: return null }
        val instance = model.free.removeFirst()
        scene?.addEntities(instance.entities)
        return Case(model, instance)
    }

    private fun releaseCase(slot: Case) {
        slot.request?.cancel()
        scene?.removeEntities(slot.instance.entities)
        setCover(slot, null)
        slot.model.free.addLast(slot.instance)
    }

    private fun bindCase(slot: Case, game: GameEntry) {
        slot.request?.cancel()
        if (slot.game != game) setCover(slot, null)
        slot.game = game
        val eng = engine ?: return
        slot.request = covers?.load(game) { bitmap ->
            setCover(slot, uploadTexture(eng, bitmap))
            frames.invalidate()
        }
    }

    private fun uploadTexture(eng: Engine, bitmap: Bitmap): Texture {
        val texture = Texture.Builder()
            .width(bitmap.width)
            .height(bitmap.height)
            .levels(1)
            .format(Texture.InternalFormat.SRGB8_A8)
            .build(eng)
        // The driver may still be reading pixels after setBitmap returns.
        TextureHelper.setBitmap(eng, texture, 0, bitmap, uploadHandler) { bitmap.recycle() }
        return texture
    }

    private fun setCover(slot: Case, texture: Texture?) {
        val next = texture ?: checkNotNull(placeholder)
        slot.instance.materialInstances.forEach { mi ->
            if (mi.name.contains("CoverArtwork", ignoreCase = true)) {
                mi.setParameter("baseColorIndex", 0)
                mi.setParameter("baseColorFactor", 1.0f, 1.0f, 1.0f, 1.0f)
                mi.setParameter("baseColorMap", next, sampler)
            }
        }
        slot.texture?.let { engine?.destroyTexture(it) }
        slot.texture = texture
    }

    fun resume() {
        if (isRunning) return
        frames.invalidate()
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

        if (controller.selectedIndex != lastSelection) rebuildCases(controller.games)
        if (!frames.beginIfNeeded(controller)) return

        currentCamX = ShelfWindow.nextCameraX(currentCamX, controller.targetCameraX)
        val targetZ = if (controller.isInspecting) 0.56f else 0.63f
        currentCamZ = if (abs(targetZ - currentCamZ) < 0.0001f) targetZ
            else currentCamZ + (targetZ - currentCamZ) * 0.14f

        // Slightly lower lookAt Y so the 3D boxart sits higher in the frame,
        // leaving clean space directly underneath for the centered game title.
        camera?.lookAt(
            0.0, 0.112, currentCamZ.toDouble(),
            0.0, 0.072, 0.0,
            0.0, 1.0, 0.0,
        )

        val tm = eng.transformManager
        cases.forEach { index, slot ->
            buildTransform(tmpMatrix, controller.poseFor(index))
            val inst = tm.getInstance(slot.instance.root)
            if (inst != 0) tm.setTransform(inst, tmpMatrix)
        }

        if (r.beginFrame(sc, frameTimeNanos)) {
            r.render(v)
            r.endFrame()
            if (currentCamX == controller.targetCameraX && currentCamZ == targetZ) frames.rendered(controller)
        }
    }

    private fun buildTransform(out: FloatArray, pose: ShelfPose) {
        Matrix.setIdentityM(out, 0)
        // Scroll the cases past a stationary shelf and lights, even for the 10,000th game.
        Matrix.translateM(out, 0, pose.x - currentCamX, pose.y, pose.z)
        Matrix.rotateM(out, 0, Math.toDegrees(pose.rotY.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.rotateM(out, 0, Math.toDegrees(pose.rotX.toDouble()).toFloat(), 1f, 0f, 0f)
    }

    fun destroy() {
        pause()
        uiHelper?.detach()
        uiHelper = null
        val eng = engine ?: return
        val loader = assetLoader
        covers?.close()
        covers = null
        cases.clear()
        models.values.forEach { loader?.destroyAsset(it.asset) }
        models.clear()
        placeholder?.let { eng.destroyTexture(it) }
        placeholder = null
        shelfAsset?.let {
            scene?.removeEntities(it.entities)
            loader?.destroyAsset(it)
        }
        shelfAsset = null
        resourceLoader?.destroy()
        assetLoader?.destroy()
        materialProvider?.destroyMaterials()
        materialProvider?.destroy()
        lightEntities.forEach {
            scene?.removeEntity(it)
            eng.destroyEntity(it)
            EntityManager.get().destroy(it)
        }
        lightEntities.clear()
        view?.let { eng.destroyView(it) }
        scene?.let { eng.destroyScene(it) }
        renderer?.let { eng.destroyRenderer(it) }
        camera?.let {
            val entity = it.entity
            eng.destroyCameraComponent(entity)
            EntityManager.get().destroy(entity)
        }
        swapChain?.let { eng.destroySwapChain(it) }
        eng.destroy()
        engine = null
    }
}
