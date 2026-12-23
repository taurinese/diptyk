package dev.diptyk.launcher.display

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.diptyk.launcher.launch.EmulatorLauncher
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.CoverFetcher
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.RomScanner
import dev.diptyk.launcher.library.StorageRoots
import dev.diptyk.launcher.library.ScanStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import dev.diptyk.launcher.state.ConsolePreferences
import dev.diptyk.launcher.state.LauncherSettings
import dev.diptyk.launcher.state.LauncherState
import dev.diptyk.launcher.state.LibraryMetadataStore
import dev.diptyk.launcher.state.StudioZone
import dev.diptyk.launcher.update.AppUpdateChecker
import dev.diptyk.launcher.update.UpdateCheckResult
import dev.diptyk.launcher.ui.ConsoleGameFilter
import dev.diptyk.launcher.ui.LaptopAction
import dev.diptyk.launcher.ui.TopStudioView
import dev.diptyk.launcher.ui.ZoneInputHandler
import dev.diptyk.launcher.wifidrop.LanAddressResolver
import dev.diptyk.launcher.wifidrop.WifiDropServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    val launcherState = LauncherState()
    private val zoneInputHandler = ZoneInputHandler(launcherState)
    private val storage by lazy { StorageRoots(this) }
    private val scanLock = Mutex()
    private var scanJob: Job? = null
    private var coverJob: Job? = null
    private var diagnostics = ""

    private lateinit var displayManager: DisplayManager
    private lateinit var consolePreferences: ConsolePreferences
    private lateinit var launcherSettings: LauncherSettings
    private lateinit var metadataStore: LibraryMetadataStore
    private lateinit var coverFetcher: CoverFetcher
    private val updateChecker = AppUpdateChecker()
    private lateinit var topStudioView: TopStudioView
    private var activeSessionGameId: String? = null
    private var activeSessionStartMs: Long = 0L
    private var uiScope: CoroutineScope? = null
    private var bottomPresentation: BottomPresentation? = null
    private var attachedDisplayId: Int? = null
    private var cachedGames: List<GameEntry> = emptyList()
    private var lastAppliedConsoleId: String? = null
    private var wifiDropServer: WifiDropServer? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = attachSecondaryDisplayIfAvailable()
        override fun onDisplayRemoved(displayId: Int) = handleDisplayRemoved(displayId)
        override fun onDisplayChanged(displayId: Int) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()

        consolePreferences = ConsolePreferences(this)
        launcherSettings = LauncherSettings(this)
        metadataStore = LibraryMetadataStore(this)
        coverFetcher = CoverFetcher(CoverCache(File(cacheDir, "covers")))
        launcherState.selectConsole(consolePreferences.loadActiveConsoleId())

        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        topStudioView = TopStudioView(this) { zone ->
            launcherState.selectZone(zone)
        }
        setContentView(topStudioView)
        storage.guide(this)
    }

    override fun onStart() {
        super.onStart()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        uiScope = scope
        scope.launch {
            launcherState.uiState.collect { ui ->
                topStudioView.render(ui.activeConsoleId, ui.activeZone)
                bottomPresentation?.showZone(ui.activeZone)
                bottomPresentation?.consoleSwitcherView?.setActiveConsoleId(ui.activeConsoleId)
                if (ui.activeZone != StudioZone.PC || !ui.secondaryDisplayConnected) stopWifiDropServer()
                if (ui.activeConsoleId != lastAppliedConsoleId) {
                    lastAppliedConsoleId = ui.activeConsoleId
                    applyFilteredGames(ui.activeConsoleId)
                }
            }
        }
        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        attachSecondaryDisplayIfAvailable()
        rescanLibraryAsync()
    }

    override fun onResume() {
        super.onResume()
        val gameId = activeSessionGameId
        if (gameId != null && activeSessionStartMs > 0L) {
            val elapsed = System.currentTimeMillis() - activeSessionStartMs
            metadataStore.addPlaytime(gameId, elapsed)
            activeSessionGameId = null
            activeSessionStartMs = 0L
            bottomPresentation?.shelfView?.refreshMetadata()
        }
    }

    override fun onStop() {
        stopWifiDropServer()
        uiScope?.cancel()
        uiScope = null
        displayManager.unregisterDisplayListener(displayListener)
        detachSecondaryDisplay()
        super.onStop()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (launcherState.uiState.value.activeZone != StudioZone.SHELF) {
                launcherState.selectZone(StudioZone.SHELF)
            }
            return true
        }
        if (zoneInputHandler.onKeyDown(keyCode)) return true

        val activeZone = launcherState.uiState.value.activeZone
        if (activeZone == StudioZone.TV) {
            val switcher = bottomPresentation?.consoleSwitcherView
            if (switcher != null) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> { switcher.moveFocus(-1); return true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { switcher.moveFocus(1); return true }
                    KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_DPAD_UP -> { switcher.cycleBrand(-1); return true }
                    KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_DPAD_DOWN -> { switcher.cycleBrand(1); return true }
                    KeyEvent.KEYCODE_BUTTON_A -> { switcher.confirmSelection(); return true }
                    KeyEvent.KEYCODE_BUTTON_B -> { launcherState.selectZone(StudioZone.SHELF); return true }
                }
            }
        }

        if (activeZone == StudioZone.PC) {
            val laptop = bottomPresentation?.laptopZoneView
            if (laptop != null) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> { laptop.moveFocus(-1); return true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> { laptop.moveFocus(1); return true }
                    KeyEvent.KEYCODE_BUTTON_A -> { laptop.confirmAction(); return true }
                    KeyEvent.KEYCODE_BUTTON_B -> { launcherState.selectZone(StudioZone.SHELF); return true }
                }
            }
        }

        val shelf = bottomPresentation?.shelfView
        if (shelf != null && activeZone == StudioZone.SHELF) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { shelf.step(-1); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { shelf.step(1); return true }
                KeyEvent.KEYCODE_BUTTON_L2 -> { shelf.cycleFilter(-1); return true }
                KeyEvent.KEYCODE_BUTTON_R2 -> { shelf.cycleFilter(1); return true }
                KeyEvent.KEYCODE_BUTTON_X -> { shelf.toggleSelectedFavorite(); return true }
                KeyEvent.KEYCODE_BUTTON_Y -> { shelf.toggleInspect(); return true }
                KeyEvent.KEYCODE_BUTTON_B -> if (shelf.controller.isInspecting) {
                    shelf.exitInspect(); return true
                }
                KeyEvent.KEYCODE_BUTTON_A -> { shelf.launchSelected(); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun onSelectConsole(consoleId: String) {
        consolePreferences.saveActiveConsoleId(consoleId)
        launcherState.selectConsole(consoleId)
    }

    private fun onLaptopAction(action: LaptopAction) {
        when (action) {
            LaptopAction.STORAGE -> storage.edit(this) { rescanLibraryAsync() }
            LaptopAction.WIFI_DROP -> when {
                wifiDropServer?.isRunning == true -> stopWifiDropServer()
                !storage.hasAccess() -> storage.edit(this) {}
                else -> startWifiDropServer()
            }
            LaptopAction.MOONLIGHT -> launchStandaloneTool(EmulatorLauncher.PKG_MOONLIGHT)
            LaptopAction.OBTAINIUM -> launchStandaloneTool(EmulatorLauncher.PKG_OBTAINIUM)
            LaptopAction.RESCAN_LIBRARY -> {
                bottomPresentation?.laptopZoneView?.setLastTransfer("Analyse des dossiers…")
                rescanLibraryAsync()
            }
            LaptopAction.HOME_LAUNCHER -> {
                runCatching {
                    startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure {
                    Toast.makeText(this, "Impossible d'ouvrir les paramètres Accueil", Toast.LENGTH_SHORT).show()
                }
            }
            LaptopAction.SWAP_SCREENS -> {
                val swapped = launcherSettings.toggleSwapScreens()
                bottomPresentation?.laptopZoneView?.setSwapScreensState(swapped)
                val msg = if (swapped) "Inversion Haut ↔ Bas activée" else "Inversion Haut ↔ Bas désactivée"
                bottomPresentation?.laptopZoneView?.setLastTransfer(msg)
            }
            LaptopAction.AUTO_UPDATE -> checkAndInstallUpdateAsync()
        }
    }

    private fun checkAndInstallUpdateAsync() {
        val currentVersion = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "0.0.0"
        }.getOrDefault("0.0.0")
        bottomPresentation?.laptopZoneView?.setLastTransfer("Vérification des mises à jour (v$currentVersion)…")

        uiScope?.launch {
            val result = withContext(Dispatchers.IO) { updateChecker.checkForUpdate(currentVersion) }
            when (result) {
                is UpdateCheckResult.NoReleasePublished -> {
                    bottomPresentation?.laptopZoneView?.setLastTransfer("Aucune release publiée pour l'instant (v$currentVersion)")
                }
                is UpdateCheckResult.UpToDate -> {
                    bottomPresentation?.laptopZoneView?.setLastTransfer("Déjà à jour (v${result.currentVersion})")
                }
                is UpdateCheckResult.Error -> {
                    bottomPresentation?.laptopZoneView?.setLastTransfer("Erreur mise à jour : ${result.message}")
                }
                is UpdateCheckResult.UpdateAvailable -> {
                    val apkUrl = result.release.apkDownloadUrl ?: return@launch
                    bottomPresentation?.laptopZoneView?.setLastTransfer("Téléchargement de ${result.release.tagName}…")
                    val dest = File(File(cacheDir, "updates"), "diptyk-${result.release.tagName}.apk")
                    val downloaded = withContext(Dispatchers.IO) { updateChecker.downloadApk(apkUrl, dest) }
                    downloaded.onSuccess { apkFile ->
                        bottomPresentation?.laptopZoneView?.setLastTransfer("Installation de ${result.release.tagName}…")
                        runCatching { startActivity(AppUpdateChecker.buildInstallIntent(this@MainActivity, apkFile)) }
                            .onFailure { err ->
                                bottomPresentation?.laptopZoneView?.setLastTransfer("Erreur installeur : ${err.message}")
                            }
                    }.onFailure { err ->
                        bottomPresentation?.laptopZoneView?.setLastTransfer("Téléchargement échoué : ${err.message}")
                    }
                }
            }
        }
    }

    private fun launchStandaloneTool(packageName: String) {
        EmulatorLauncher.launchApp(this, packageName).onFailure { err ->
            Toast.makeText(this, err.message ?: "Application non installée", Toast.LENGTH_SHORT).show()
        }
    }

    private fun rescanLibraryAsync(afterTransfer: Boolean = false) {
        scanJob?.cancel()
        scanJob = uiScope?.launch {
            if (afterTransfer) delay(600)
            if (!storage.hasAccess()) {
                diagnostics = "Accès requis · Outils → Dossiers de jeux"
                bottomPresentation?.laptopZoneView?.setLastTransfer(diagnostics)
                return@launch
            }
            val report = try {
                scanLock.withLock {
                    withContext(Dispatchers.IO) { RomScanner(storage.roots()).scan() }
                }
            } catch (_: SecurityException) {
                bottomPresentation?.laptopZoneView?.setLastTransfer("Accès au stockage refusé")
                return@launch
            }
            diagnostics = report.roots.joinToString("\n") { root ->
                val result = when (root.status) {
                    ScanStatus.MISSING -> "Dossier absent"
                    ScanStatus.NOT_A_DIRECTORY -> "Chemin invalide"
                    ScanStatus.INACCESSIBLE -> "Lecture impossible"
                    ScanStatus.EMPTY -> "Dossier vide"
                    ScanStatus.UNSUPPORTED -> "Format non reconnu"
                    ScanStatus.DUPLICATE -> "Déjà analysé"
                    ScanStatus.SCANNED -> "${root.gameCount} jeux"
                }
                "${root.path} · $result"
            }
            bottomPresentation?.laptopZoneView?.setLastTransfer(diagnostics)
            if (report.games != cachedGames || coverJob?.isActive != true) {
                cachedGames = report.games
                syncBottomLibrary()
                coverJob?.cancel()
                coverJob = uiScope?.launch {
                    coverFetcher.fetchMissingCovers(report.games) { game, _ ->
                        runOnUiThread { bottomPresentation?.shelfView?.refreshCover(game) }
                    }
                }
            }
        }
    }

    private fun startWifiDropServer() {
        val server = WifiDropServer(
            port = WifiDropServer.DEFAULT_PORT,
            onFileReceived = { file, _ ->
                runOnUiThread {
                    bottomPresentation?.laptopZoneView?.setLastTransfer("Reçu : ${file.name}")
                    rescanLibraryAsync(afterTransfer = true)
                }
            },
        )
        runCatching {
            server.start()
            wifiDropServer = server
            bottomPresentation?.laptopZoneView?.setServerState(
                running = true,
                ipv4 = LanAddressResolver.findLocalIpv4(this),
                port = server.boundPort,
                code = server.sessionCode,
            )
        }.onFailure { err ->
            server.stop()
            wifiDropServer = null
            bottomPresentation?.laptopZoneView?.setLastTransfer("Erreur serveur : ${err.message}")
        }
    }

    private fun stopWifiDropServer() {
        wifiDropServer?.stop()
        wifiDropServer = null
        bottomPresentation?.laptopZoneView?.setServerState(
            running = false,
            ipv4 = null,
            port = WifiDropServer.DEFAULT_PORT,
        )
    }

    private fun syncBottomLibrary() {
        val counts = cachedGames.groupingBy { it.systemId }.eachCount()
        bottomPresentation?.consoleSwitcherView?.setGameCounts(counts)
        applyFilteredGames(launcherState.uiState.value.activeConsoleId)
    }

    private fun applyFilteredGames(consoleId: String) {
        val filtered = ConsoleGameFilter.filterByConsole(cachedGames, consoleId)
        bottomPresentation?.shelfView?.setGames(filtered)
    }

    private fun launchGame(game: GameEntry) {
        bottomPresentation?.shelfView?.onStopRendering()
        EmulatorLauncher.launch(this, game).onSuccess {
            val now = System.currentTimeMillis()
            metadataStore.recordLaunch(game.id, now)
            activeSessionGameId = game.id
            activeSessionStartMs = now
        }.onFailure { err ->
            bottomPresentation?.shelfView?.onStartRendering()
            Toast.makeText(this, err.message ?: "Emulator launch failed", Toast.LENGTH_SHORT).show()
        }
    }

    internal fun attachSecondaryDisplayIfAvailable() {
        val secondary = SecondaryDisplaySelector.findSecondaryDisplay(displayManager)
        if (secondary == null) {
            detachSecondaryDisplay()
            return
        }
        if (attachedDisplayId == secondary.displayId && bottomPresentation?.isShowing == true) {
            return
        }
        detachSecondaryDisplay()
        runCatching {
            val presentation = BottomPresentation(
                this,
                secondary,
                launcherState,
                ::launchGame,
                ::onSelectConsole,
                ::onLaptopAction,
                metadataStore,
                ::rescanLibraryAsync,
            )
            presentation.show()
            presentation.laptopZoneView?.setLastTransfer(diagnostics)
            presentation.laptopZoneView?.setSwapScreensState(launcherSettings.swapScreens)
            bottomPresentation = presentation
            attachedDisplayId = secondary.displayId
            syncBottomLibrary()
            launcherState.setSecondaryDisplayConnected(true)
        }.onFailure {
            detachSecondaryDisplay()
        }
    }

    internal fun handleDisplayRemoved(displayId: Int) {
        if (attachedDisplayId == displayId || bottomPresentation == null) {
            detachSecondaryDisplay()
        }
    }

    private fun detachSecondaryDisplay() {
        runCatching { bottomPresentation?.dismiss() }
        bottomPresentation = null
        attachedDisplayId = null
        launcherState.setSecondaryDisplayConnected(false)
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
