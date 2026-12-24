package dev.diptyk.launcher.ui

import android.content.Context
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
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import dev.diptyk.launcher.library.SystemSpec
import java.nio.ByteBuffer

/**
 * Native Google Filament (Vulkan PBR) renderer for the brand-grouped 3D console carousel on Display 4.
 * Loads Blender-exported console .glb models and smoothly glides horizontally between them.
 */
class FilamentConsoleRenderer(
    private val context: Context,
    private val surfaceView: SurfaceView,
    private val controller: ConsoleCarouselController,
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

    private var renderedSystems: List<SystemSpec> = emptyList()
    // Keep the carousel index even if a model fails to load.
    private val consoleAssets = mutableMapOf<Int, FilamentAsset>()
    private val lightEntities = mutableListOf<Int>()

    private var currentCamX = 0f
    private var startTimeNanos = 0L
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

        val bands = floatArrayOf(
            0.26f, 0.27f, 0.30f,
            0.06f, 0.06f, 0.07f,
            0.03f, 0.03f, 0.04f,
        )
        scene?.indirectLight = IndirectLight.Builder()
            .irradiance(1, bands)
            .intensity(22_000f)
            .build(eng)

        view?.colorGrading = ColorGrading.Builder()
            .toneMapping(ColorGrading.ToneMapping.ACES)
            .build(eng)

        view?.scene = scene
        view?.camera = camera

        setupStudioLights(eng)

        materialProvider = UbershaderProvider(eng)
        assetLoader = AssetLoader(eng, materialProvider!!, EntityManager.get())
        resourceLoader = ResourceLoader(eng)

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
                    camera?.setProjection(30.0, aspect, 0.05, 10.0, Camera.Fov.VERTICAL)
                }
            }
            attachTo(surfaceView)
        }
    }

    private fun setupStudioLights(eng: Engine) {
        val key = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.98f, 0.98f, 1.0f)
            .intensity(65_000f)
            .direction(-0.25f, -0.70f, -0.66f)
            .castShadows(true)
            .build(eng, key)
        scene?.addEntity(key)
        lightEntities.add(key)

        val rim = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.65f, 0.80f, 1.0f)
            .intensity(28_000f)
            .direction(0.55f, -0.35f, 0.75f)
            .build(eng, rim)
        scene?.addEntity(rim)
        lightEntities.add(rim)
    }

    private fun syncConsoles() {
        val systems = controller.systems
        if (renderedSystems == systems) return
        val loader = assetLoader ?: return
        val res = resourceLoader ?: return
        val sc = scene ?: return

        consoleAssets.values.forEach { asset ->
            sc.removeEntities(asset.entities)
            loader.destroyAsset(asset)
        }
        consoleAssets.clear()

        systems.forEachIndexed { index, spec ->
            val bytes = runCatching {
                context.assets.open(spec.consoleModelAsset).use { it.readBytes() }
            }.getOrNull() ?: return@forEachIndexed
            val asset = loader.createAsset(ByteBuffer.wrap(bytes)) ?: return@forEachIndexed
            res.loadResources(asset)
            asset.releaseSourceData()
            sc.addEntities(asset.entities)
            consoleAssets[index] = asset
        }
        renderedSystems = systems
        currentCamX = controller.targetCameraX
    }

    fun resume() {
        if (isRunning) return
        isRunning = true
        startTimeNanos = 0L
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

        // Reconcile on the rendering thread, including same-brand changes made while paused.
        syncConsoles()
        if (startTimeNanos == 0L) startTimeNanos = frameTimeNanos
        val elapsedSec = (frameTimeNanos - startTimeNanos) / 1_000_000_000f

        currentCamX += (controller.targetCameraX - currentCamX) * 0.14f

        camera?.lookAt(
            currentCamX.toDouble(), 0.21, 0.54,
            currentCamX.toDouble(), 0.055, 0.0,
            0.0, 1.0, 0.0,
        )

        val tm = eng.transformManager
        consoleAssets.forEach { (idx, asset) ->
            val pose = controller.poseFor(idx, elapsedSec)
            buildTransform(tmpMatrix, pose)
            val inst = tm.getInstance(asset.root)
            if (inst != 0) tm.setTransform(inst, tmpMatrix)
        }

        if (r.beginFrame(sc, frameTimeNanos)) {
            r.render(v)
            r.endFrame()
        }
    }

    private fun buildTransform(out: FloatArray, pose: ConsolePose) {
        Matrix.setIdentityM(out, 0)
        Matrix.translateM(out, 0, pose.x, pose.y, pose.z)
        Matrix.rotateM(out, 0, Math.toDegrees(pose.rotY.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.scaleM(out, 0, pose.scale, pose.scale, pose.scale)
    }

    fun destroy() {
        pause()
        uiHelper?.detach()
        uiHelper = null
        val eng = engine ?: return
        val loader = assetLoader
        consoleAssets.values.forEach { asset ->
            scene?.removeEntities(asset.entities)
            loader?.destroyAsset(asset)
        }
        consoleAssets.clear()
        renderedSystems = emptyList()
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
