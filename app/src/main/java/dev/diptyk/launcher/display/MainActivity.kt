package dev.diptyk.launcher.display

import android.content.Context
import dev.diptyk.launcher.R
import dev.diptyk.launcher.state.PlaySessionStore
import dev.diptyk.launcher.state.ResumeResolution
import dev.diptyk.launcher.state.SessionClock
import dev.diptyk.launcher.state.SessionFinishResult
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.KeyEvent
import android.widget.FrameLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.diptyk.launcher.companion.AndroidCompanionEnvironment
import dev.diptyk.launcher.companion.CompanionEnvironment
import dev.diptyk.launcher.companion.CompanionLauncher
import dev.diptyk.launcher.companion.CompanionOptIn
import dev.diptyk.launcher.companion.CompanionPolicy.COMPANION_DISPLAY_ID
import dev.diptyk.launcher.companion.CompanionRequest
import dev.diptyk.launcher.launch.EmulatorLauncher
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.CoverFetcher
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.StorageRoots
import dev.diptyk.launcher.library.ScanStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import dev.diptyk.launcher.library.LibraryIndex
import dev.diptyk.launcher.state.ConsolePreferences
import dev.diptyk.launcher.state.LauncherSettings
import dev.diptyk.launcher.state.LauncherState
import dev.diptyk.launcher.state.LibraryMetadataStore
import dev.diptyk.launcher.state.StudioZone
import dev.diptyk.launcher.ui.BottomShelfView
import dev.diptyk.launcher.ui.ConsoleGameFilter
import dev.diptyk.launcher.ui.ConsoleSwitcherView
import dev.diptyk.launcher.ui.GameJournal
import dev.diptyk.launcher.ui.LibraryBrowser
import dev.diptyk.launcher.ui.ShelfFilterMode
import dev.diptyk.launcher.ui.LaptopAction
import dev.diptyk.launcher.ui.LaptopZoneView
import dev.diptyk.launcher.ui.TopStudioView
import android.view.InputDevice
import android.view.MotionEvent
import dev.diptyk.launcher.ui.ShelfWindow
import dev.diptyk.launcher.ui.ShelfInput
import dev.diptyk.launcher.ui.ZoneInputHandler
import dev.diptyk.launcher.update.AppUpdateChecker
import dev.diptyk.launcher.update.UpdateCheckResult
import dev.diptyk.launcher.wifidrop.LanAddressResolver
import dev.diptyk.launcher.wifidrop.TransferHistory
import dev.diptyk.launcher.wifidrop.CoverImport
import dev.diptyk.launcher.wifidrop.WifiDropServer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(dev.diptyk.launcher.state.LauncherLanguage.wrap(newBase))
    }

    private val backups = dev.diptyk.launcher.backup.BackupDocuments(this)
    val launcherState = LauncherState()
    private val zoneInputHandler = ZoneInputHandler(launcherState)
    private val shelfInput = ShelfInput {
        if (launcherState.uiState.value.activeZone == StudioZone.SHELF) activeShelfView?.takeUnless { it.showingDetails } else null
    }
    private val feedback by lazy { dev.diptyk.launcher.ui.ShelfFeedback(this) }
    private val shelfStateStore by lazy { dev.diptyk.launcher.state.ShelfStateStore(this) }
    private val storage by lazy { StorageRoots(this) }
    private val libraryIndex by lazy { LibraryIndex.forApp(applicationContext) }
    private var scanJob: Job? = null
    private var coverJob: Job? = null
    private var diagnostics = ""


    private lateinit var displayManager: DisplayManager
    private lateinit var consolePreferences: ConsolePreferences
    private lateinit var launcherSettings: LauncherSettings
    private lateinit var metadataStore: LibraryMetadataStore
    private lateinit var coverFetcher: CoverFetcher
    private val updateChecker = AppUpdateChecker()

    private lateinit var primaryContainer: FrameLayout
    private var primaryRole: DisplaySurfaceRole? = null
    private var primaryStudioView: TopStudioView? = null
    private var primaryInteractionHost: InteractionSurfaceHost? = null

    private val playSessionStore by lazy { PlaySessionStore(this, clock = sessionClockFactory(this)) }
    private val companionJournal by lazy { GameJournal(this) }
    private val companionOptIn by lazy { CompanionOptIn(this) }
    private val companionEnvironment by lazy { companionEnvironmentFactory(this) }
    private val companionLauncher by lazy { CompanionLauncher(companionEnvironment) }
    private var uiScope: CoroutineScope? = null
    private var bottomPresentation: BottomPresentation? = null
    private var attachedDisplayId: Int? = null
    private var attachedSecondaryRole: DisplaySurfaceRole? = null
    private val gameDetails by lazy { dev.diptyk.launcher.library.GameMetadataStore(this) }
    private var sourceGames: List<GameEntry> = emptyList()
    private var cachedGames: List<GameEntry> = emptyList()
    private var lastAppliedConsoleId: String? = null
    private val transferHistory by lazy { TransferHistory(applicationContext) }
    private var progressJob: Job? = null
    private var wifiDropServer: WifiDropServer? = null
    private var isActivityStarted: Boolean = false
    private var isReconcilingDisplays: Boolean = false
    private var lastInteractionSnapshot: InteractionUiSnapshot = InteractionUiSnapshot()
    private var lastTransferMessage: String? = null

    internal val primaryRootView: FrameLayout
        get() = primaryContainer

    internal val currentPrimaryRole: DisplaySurfaceRole?
        get() = primaryRole

    internal val currentSecondaryRole: DisplaySurfaceRole?
        get() = attachedSecondaryRole

    internal val activePresentation: BottomPresentation?
        get() = bottomPresentation

    internal val activeTopStudioView: TopStudioView?
        get() = primaryStudioView ?: bottomPresentation?.studioView

    internal val activeInteractionHost: InteractionSurfaceHost?
        get() = primaryInteractionHost ?: bottomPresentation?.interactionHost

    internal val activeShelfView: BottomShelfView?
        get() = activeInteractionHost?.shelfView

    internal val activeConsoleSwitcherView: ConsoleSwitcherView?
        get() = activeInteractionHost?.consoleSwitcherView

    internal val activeLaptopZoneView: LaptopZoneView?
        get() = activeInteractionHost?.laptopZoneView

    internal val liveInteractionHostCount: Int
        get() = listOfNotNull(
            primaryInteractionHost?.takeUnless { it.isDestroyed },
            bottomPresentation?.interactionHost?.takeUnless { it.isDestroyed },
        ).size

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = attachSecondaryDisplayIfAvailable()
        override fun onDisplayRemoved(displayId: Int) = handleDisplayRemoved(displayId)
        override fun onDisplayChanged(displayId: Int) = handleDisplayChanged(displayId)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()

        consolePreferences = ConsolePreferences(this)
        launcherSettings = LauncherSettings(this)
        val filter = getSharedPreferences(LauncherSettings.DEFAULT_PREFS_NAME, MODE_PRIVATE)
            .getString("shelf_filter", null)
        ShelfFilterMode.entries.firstOrNull { it.name == filter }?.let { mode ->
            val current = consolePreferences.loadActiveConsoleId()
            if (!getSharedPreferences(dev.diptyk.launcher.state.ShelfStateStore.DEFAULT_PREFS_NAME, MODE_PRIVATE)
                    .contains("filter:$current")) shelfStateStore.saveFilterMode(current, mode)
            getSharedPreferences(LauncherSettings.DEFAULT_PREFS_NAME, MODE_PRIVATE).edit().remove("shelf_filter").apply()
        }
        metadataStore = LibraryMetadataStore(this)
        coverFetcher = CoverFetcher(CoverCache(File(cacheDir, "covers"), details = gameDetails::load))
        launcherState.selectConsole(consolePreferences.loadActiveConsoleId())

        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        primaryContainer = FrameLayout(this)
        setContentView(primaryContainer)
        storage.guide(this)
        reconcileDisplaySurfaces()
    }

    override fun onStart() {
        super.onStart()
        feedback.prepare()
        isActivityStarted = true
        primaryInteractionHost?.onStart()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        uiScope = scope
        scope.launch {
            launcherState.uiState.collect { ui ->
                if (ui.activeZone != StudioZone.SHELF || ui.activeConsoleId != lastAppliedConsoleId) shelfInput.stop()
                activeTopStudioView?.render(ui.activeConsoleId, ui.activeZone)
                activeInteractionHost?.showZone(ui.activeZone)
                activeConsoleSwitcherView?.setActiveConsoleId(ui.activeConsoleId)
                if (ui.activeZone != StudioZone.PC || !ui.secondaryDisplayConnected) stopWifiDropServer()
                if (ui.activeConsoleId != lastAppliedConsoleId) {
                    lastAppliedConsoleId = ui.activeConsoleId
                    applyFilteredGames(ui.activeConsoleId, restoreConsoleState = true)
                }
                syncStudioScreenshot()
            }
        }
        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        reconcileDisplaySurfaces()
        rescanLibraryAsync()
    }

    override fun onResume() {
        super.onResume()
        // Back in the launcher: the game is gone, so the second-screen companion must go too.
        closeCompanion()
        when (val finished = playSessionStore.finishActiveSession()) {
            is SessionFinishResult.Completed -> {
                metadataStore.addPlaytime(finished.gameId, finished.estimatedDurationMs)
                activeShelfView?.refreshMetadata()
            }
            is SessionFinishResult.Discarded,
            SessionFinishResult.None -> Unit
        }
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK) && shelfInput.motion(event)) return true
        return super.onGenericMotionEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus) shelfInput.stop()
        super.onWindowFocusChanged(hasFocus)
    }

    override fun onPause() {
        shelfInput.stop()
        super.onPause()
    }

    override fun onStop() {
        isActivityStarted = false
        // The companion deliberately survives: a full-screen emulator covers the launcher, and the
        // note has to stay on the second panel while the game runs. onResume closes it on return.
        stopWifiDropServer()
        uiScope?.cancel()
        uiScope = null
        displayManager.unregisterDisplayListener(displayListener)
        primaryInteractionHost?.onStop()
        detachSecondaryDisplay()
        feedback.close()
        super.onStop()
    }

    override fun onDestroy() {
        isActivityStarted = false
        detachSecondaryDisplay()
        teardownPrimarySurface()
        backups.close()
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (launcherState.uiState.value.activeZone == StudioZone.SHELF &&
            activeShelfView?.handleDetailsKey(keyCode, event?.repeatCount ?: 0) == true) return true
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (launcherState.uiState.value.activeZone != StudioZone.SHELF) {
                launcherState.selectZone(StudioZone.SHELF)
            }
            return true
        }
        if (zoneInputHandler.onKeyDown(keyCode)) return true

        val activeZone = launcherState.uiState.value.activeZone
        if (activeZone == StudioZone.TV) {
            val switcher = activeConsoleSwitcherView
            if (switcher != null) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> { switcher.moveFocus(-1); return true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { switcher.moveFocus(1); return true }
                    KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_DPAD_UP -> { switcher.cycleBrand(-1); return true }
                    KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_DPAD_DOWN -> { switcher.cycleBrand(1); return true }
                    KeyEvent.KEYCODE_BUTTON_X -> {
                        if ((event?.repeatCount ?: 0) == 0) switcher.toggleHideEmptyConsoles()
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_A -> { switcher.confirmSelection(); return true }
                    KeyEvent.KEYCODE_BUTTON_B -> { launcherState.selectZone(StudioZone.SHELF); return true }
                }
            }
        }

        if (activeZone == StudioZone.PC) {
            val laptop = activeLaptopZoneView
            if (laptop != null) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> { laptop.moveFocus(-1); return true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> { laptop.moveFocus(1); return true }
                    KeyEvent.KEYCODE_BUTTON_A -> { laptop.confirmAction(); return true }
                    KeyEvent.KEYCODE_BUTTON_B -> { launcherState.selectZone(StudioZone.SHELF); return true }
                }
            }
        }

        val shelf = activeShelfView
        if (shelf != null && activeZone == StudioZone.SHELF) {
            if (shelfInput.key(shelf, keyCode, event?.repeatCount ?: 0)) return true
            when (keyCode) {
                KeyEvent.KEYCODE_BUTTON_L2 -> { shelf.cycleFilter(-1); return true }
                KeyEvent.KEYCODE_BUTTON_R2 -> { shelf.cycleFilter(1); return true }
                KeyEvent.KEYCODE_BUTTON_START -> { showLibrary(); return true }
                KeyEvent.KEYCODE_BUTTON_X -> {
                    if ((event?.repeatCount ?: 0) == 0) {
                        if (shelf.controller.isInspecting) shelf.showDetails() else shelf.toggleSelectedFavorite()
                    }
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_Y -> { shelf.toggleInspect(); return true }
                KeyEvent.KEYCODE_BUTTON_B -> if (shelf.controller.isInspecting) {
                    shelf.exitInspect(); return true
                }
                KeyEvent.KEYCODE_BUTTON_A -> { shelf.launchSelected(); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun showLibrary() {
        LibraryBrowser(this, cachedGames, metadataStore) { game ->
            val console = game.systemId.folderName
            shelfStateStore.saveFilterMode(console, ShelfFilterMode.ALL)
            shelfStateStore.saveSelectedGameId(console, game.id)
            onSelectConsole(console)
            launcherState.selectZone(StudioZone.SHELF)
            applyFilteredGames(console, restoreConsoleState = true)
        }.apply {
            onMetadataChanged = { id ->
                applyLibraryGames(sourceGames)
                cachedGames.firstOrNull { it.id == id }?.let { activeShelfView?.refreshCover(it) }
            }
            setOnDismissListener { activeShelfView?.refreshMetadata() }
            show()
        }
    }

    private fun onSelectConsole(consoleId: String) {
        consolePreferences.saveActiveConsoleId(consoleId)
        launcherState.selectConsole(consoleId)
    }

    private fun resumeLastGame() {
        when (val resolution = playSessionStore.resolveLastGame(cachedGames, metadataStore)) {
            is ResumeResolution.Ready -> {
                val game = resolution.game
                val consoleId = game.systemId.folderName
                if (launchGame(game)) {
                    shelfStateStore.saveSelectedGameId(consoleId, game.id)
                    if (launcherState.uiState.value.activeConsoleId == consoleId) {
                        activeShelfView?.refreshMetadata()
                        activeShelfView?.selectGameById(game.id, notify = false)
                    } else {
                        onSelectConsole(consoleId)
                    }
                    updateTransferStatus(getString(R.string.resume_success, game.title))
                } else {
                    updateTransferStatus(getString(R.string.resume_failed, game.title))
                }
            }
            is ResumeResolution.MissingRom -> {
                val msg = getString(R.string.resume_missing, resolution.lastPlayed.title)
                updateTransferStatus(msg)
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
            ResumeResolution.None -> {
                val msg = getString(R.string.resume_empty)
                updateTransferStatus(msg)
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun onLaptopAction(action: LaptopAction) {
        when (action) {
            LaptopAction.TRANSFER_HISTORY -> transferHistory.show(this)
            LaptopAction.RESUME -> resumeLastGame()
            LaptopAction.ANDROID_APPS -> dev.diptyk.launcher.apps.AndroidAppsDialog(this).show()
            LaptopAction.FEEDBACK -> feedback.show(this)
            LaptopAction.LANGUAGE -> dev.diptyk.launcher.state.LauncherLanguage.showPicker(this)
            LaptopAction.BACKUP -> backups.show(activeShelfView?.filterMode ?: lastInteractionSnapshot.shelfFilterMode)
            LaptopAction.EMULATORS -> {
                val system = dev.diptyk.launcher.library.SystemRegistry.byFolderName(launcherState.uiState.value.activeConsoleId) ?: return
                val game = activeShelfView?.controller?.selectedGame
                val labels = listOfNotNull(system.displayName, game?.title).toTypedArray()
                android.app.AlertDialog.Builder(this).setTitle(getString(R.string.select_emulator))
                    .setItems(labels) { _, i ->
                        dev.diptyk.launcher.launch.EmulatorSettingsDialog(this, system.id, game.takeIf { i == 1 }).show()
                    }.show()
            }
            LaptopAction.STORAGE -> storage.edit(this) { rescanLibraryAsync() }
            LaptopAction.WIFI_DROP -> when {
                wifiDropServer?.isRunning == true -> stopWifiDropServer()
                !storage.hasAccess() -> storage.edit(this) {}
                else -> startWifiDropServer()
            }
            LaptopAction.MOONLIGHT -> launchStandaloneTool(EmulatorLauncher.PKG_MOONLIGHT)
            LaptopAction.OBTAINIUM -> launchStandaloneTool(EmulatorLauncher.PKG_OBTAINIUM)
            LaptopAction.RESCAN_LIBRARY -> {
                updateTransferStatus(getString(R.string.folder_scan))
                rescanLibraryAsync()
            }
            LaptopAction.HOME_LAUNCHER -> {
                runCatching {
                    startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure {
                    Toast.makeText(this, getString(R.string.home_unavailable), Toast.LENGTH_SHORT).show()
                }
            }
            LaptopAction.SWAP_SCREENS -> {
                // Swapping roles moves every surface; a companion from the old layout cannot follow.
                closeCompanion()
                val swapped = launcherSettings.toggleSwapScreens()
                val msg = if (swapped) getString(R.string.swap_enabled) else getString(R.string.swap_disabled)
                lastTransferMessage = msg
                reconcileDisplaySurfaces()
                activeLaptopZoneView?.setSwapScreensState(swapped)
                activeLaptopZoneView?.setLastTransfer(msg)
            }
            LaptopAction.AUTO_UPDATE -> checkAndInstallUpdateAsync()
        }
    }

    private fun checkAndInstallUpdateAsync() {
        val currentVersion = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "0.0.0"
        }.getOrDefault("0.0.0")
        updateTransferStatus(getString(R.string.check_update, currentVersion))

        uiScope?.launch {
            val result = withContext(Dispatchers.IO) { updateChecker.checkForUpdate(currentVersion) }
            when (result) {
                is UpdateCheckResult.NoReleasePublished -> {
                    updateTransferStatus(getString(R.string.no_release, currentVersion))
                }
                is UpdateCheckResult.UpToDate -> {
                    updateTransferStatus(getString(R.string.up_to_date, result.currentVersion))
                }
                is UpdateCheckResult.Error -> {
                    updateTransferStatus(getString(R.string.update_error, result.message))
                }
                is UpdateCheckResult.UpdateAvailable -> {
                    val apkUrl = result.release.apkDownloadUrl ?: return@launch
                    updateTransferStatus(getString(R.string.downloading, result.release.tagName))
                    val dest = File(File(cacheDir, "updates"), "diptyk-${result.release.tagName}.apk")
                    val downloaded = withContext(Dispatchers.IO) { updateChecker.downloadApk(apkUrl, dest) }
                    downloaded.onSuccess { apkFile ->
                        updateTransferStatus(getString(R.string.installing, result.release.tagName))
                        runCatching { startActivity(AppUpdateChecker.buildInstallIntent(this@MainActivity, apkFile)) }
                            .onFailure { err ->
                                updateTransferStatus(getString(R.string.install_error, err.message))
                            }
                    }.onFailure { err ->
                        updateTransferStatus(getString(R.string.download_error, err.message))
                    }
                }
            }
        }
    }

    private fun launchStandaloneTool(packageName: String) {
        EmulatorLauncher.launchApp(this, packageName).onFailure { err ->
            Toast.makeText(this, err.message ?: getString(R.string.app_missing), Toast.LENGTH_SHORT).show()
        }
    }

    private fun rescanLibraryAsync(afterTransfer: Boolean = false) {
        scanJob?.cancel()
        scanJob = uiScope?.launch {
            if (afterTransfer) delay(600)
            if (!storage.hasAccess()) {
                diagnostics = getString(R.string.access_required)
                updateTransferStatus(diagnostics)
                return@launch
            }
            val roots = storage.roots()
            val report = try {
                if (cachedGames.isEmpty()) {
                    val warm = libraryIndex.cached(roots)
                    if (warm.isNotEmpty()) {
                        applyLibraryGames(warm)
                    }
                }
                libraryIndex.refresh(roots)
            } catch (_: SecurityException) {
                updateTransferStatus(getString(R.string.access_denied))
                return@launch
            }
            diagnostics = report.roots.joinToString("\n") { root ->
                val result = when (root.status) {
                    ScanStatus.MISSING -> getString(R.string.missing_folder)
                    ScanStatus.NOT_A_DIRECTORY -> getString(R.string.invalid_path)
                    ScanStatus.INACCESSIBLE -> getString(R.string.unreadable)
                    ScanStatus.EMPTY -> getString(R.string.empty_folder)
                    ScanStatus.UNSUPPORTED -> getString(R.string.unsupported_type)
                    ScanStatus.DUPLICATE -> getString(R.string.duplicate_scan)
                    ScanStatus.SCANNED -> resources.getQuantityString(R.plurals.game_count, root.gameCount, root.gameCount)
                }
                "${root.path} · $result"
            }
            updateTransferStatus(diagnostics)
            if (report.games != sourceGames || coverJob?.isActive != true) {
                applyLibraryGames(report.games)
                coverJob?.cancel()
                coverJob = uiScope?.launch {
                    coverFetcher.fetchMissingCovers(report.games) { game, _ ->
                        runOnUiThread { activeShelfView?.refreshCover(game) }
                    }
                }
            }
        }
    }

    private fun startWifiDropServer() {
        val existing = wifiDropServer
        if (existing != null && existing.isRunning) {
            syncWifiDropUi()
            return
        }
        val server = WifiDropServer(
            port = WifiDropServer.DEFAULT_PORT,
            onBatchReceived = { files ->
                transferHistory.record(files)
                val covers = files.filter { CoverImport.accepts(it.name) }
                    .mapTo(hashSetOf()) { it.parentFile?.name to it.nameWithoutExtension }
                runOnUiThread {
                    if (covers.isNotEmpty()) {
                        activeShelfView?.let { shelf ->
                            val center = shelf.controller.selectedIndex
                            val radius = ShelfWindow.CAPACITY / 2
                            for (i in center - radius..center + radius) {
                                val game = shelf.controller.games.getOrNull(i) ?: continue
                                if ((game.systemId.folderName to game.romFile.nameWithoutExtension) in covers) {
                                    shelf.refreshCover(game)
                                }
                            }
                        }
                    }
                    updateTransferStatus(resources.getQuantityString(R.plurals.received_files, files.size, files.size))
                    rescanLibraryAsync(afterTransfer = true)
                }
            },
        )
        runCatching {
            server.start()
            wifiDropServer = server
            progressJob = uiScope?.launch {
                server.progress.collect { progress ->
                    if (wifiDropServer === server) activeLaptopZoneView?.setProgress(progress)
                }
            }
            syncWifiDropUi()
        }.onFailure { err ->
            server.stop()
            wifiDropServer = null
            updateTransferStatus(getString(R.string.server_error, err.message))
        }
    }

    private fun stopWifiDropServer() {
        progressJob?.cancel()
        progressJob = null
        wifiDropServer?.stop()
        wifiDropServer = null
        syncWifiDropUi()
    }

    private fun syncWifiDropUi(laptop: LaptopZoneView? = activeLaptopZoneView) {
        val existing = wifiDropServer
        if (existing != null && existing.isRunning) {
            laptop?.setServerState(
                running = true,
                ipv4 = LanAddressResolver.findLocalIpv4(this),
                port = existing.boundPort,
                code = existing.sessionCode,
            )
            laptop?.setProgress(existing.progress.value)
        } else {
            laptop?.setServerState(
                running = false,
                ipv4 = null,
                port = WifiDropServer.DEFAULT_PORT,
            )
        }
    }

    private fun updateTransferStatus(message: String) {
        lastTransferMessage = message
        activeLaptopZoneView?.setLastTransfer(message)
    }

    internal fun applyLibraryGames(games: List<GameEntry>) {
        sourceGames = games
        cachedGames = gameDetails.applyTitles(games)
        syncBottomLibrary()
        syncStudioScreenshot()
    }

    private fun syncBottomLibrary() {
        val host = activeInteractionHost ?: return
        syncInteractionLibrary(host, restoreConsoleState = false)
    }

    private fun syncInteractionLibrary(
        host: InteractionSurfaceHost,
        restoreConsoleState: Boolean,
    ) {
        val counts = cachedGames.groupingBy { it.systemId }.eachCount()
        host.consoleSwitcherView.setGameCounts(counts)
        val consoleId = launcherState.uiState.value.activeConsoleId
        lastAppliedConsoleId = consoleId
        val filtered = ConsoleGameFilter.filterByConsole(cachedGames, consoleId)
        if (restoreConsoleState) {
            val saved = shelfStateStore.load(consoleId)
            host.shelfView.restoreState(saved.filterMode, saved.selectedGameId, filtered)
        } else {
            host.shelfView.setGames(filtered)
        }
    }

    private fun applyFilteredGames(consoleId: String, restoreConsoleState: Boolean = false) {
        val filtered = ConsoleGameFilter.filterByConsole(cachedGames, consoleId)
        val shelf = activeShelfView ?: return
        if (restoreConsoleState) {
            val saved = shelfStateStore.load(consoleId)
            shelf.restoreState(saved.filterMode, saved.selectedGameId, filtered)
        } else {
            shelf.setGames(filtered)
        }
    }

    private fun launchGame(game: GameEntry): Boolean {
        shelfInput.stop()
        activeShelfView?.onStopRendering()
        // Companion first so the game stays the final foreground launch; its failure is contained.
        showCompanion(game)
        var launched = false
        EmulatorLauncher.launch(this, game).onSuccess {
            val session = playSessionStore.startSession(game)
            metadataStore.recordLaunch(game.id, session.startedWallMs)
            launched = true
        }.onFailure { err ->
            // The game never started: nothing may be left pending on the second panel.
            closeCompanion()
            if (launcherState.uiState.value.activeZone == StudioZone.SHELF) {
                activeShelfView?.onStartRendering()
            }
            Toast.makeText(this, err.message ?: "Emulator launch failed", Toast.LENGTH_SHORT).show()
        }
        return launched
    }

    /**
     * Request the optional journal before launching the game. A display error must never
     * prevent the emulator from starting.
     */
    private fun showCompanion(game: GameEntry) {
        runCatching {
            companionLauncher.show(
                CompanionRequest(
                    title = game.title,
                    systemId = game.systemId,
                    optedIn = companionOptIn.isEnabled(game.id),
                    noteText = { companionJournal.note(game.id) },
                ),
            )
        }
    }

    /** Closes the second-screen companion; safe when none is showing. */
    private fun closeCompanion() {
        runCatching { companionLauncher.close() }
    }

    /** The panel was removed or moved away from its ID: re-check before keeping the note up. */
    private fun verifyCompanionDisplay() {
        runCatching {
            val panel = displayManager.getDisplay(COMPANION_DISPLAY_ID)
            if (panel == null || !panel.isValid) closeCompanion()
        }
    }

    internal fun attachSecondaryDisplayIfAvailable() {
        reconcileDisplaySurfaces()
    }

    internal fun handleDisplayChanged(displayId: Int) {
        if (displayId == COMPANION_DISPLAY_ID) verifyCompanionDisplay()
        if (displayId == Display.DEFAULT_DISPLAY || !isActivityStarted || isReconcilingDisplays) return
        reconcileDisplaySurfaces()
    }

    internal fun handleDisplayRemoved(displayId: Int) {
        // The panel hosting the companion is gone or moved: close before anything else.
        if (displayId == COMPANION_DISPLAY_ID) closeCompanion()
        if (attachedDisplayId == displayId || bottomPresentation == null) {
            detachSecondaryDisplay()
        }
    }

    private fun reconcileDisplaySurfaces() {
        if (isReconcilingDisplays || isDestroyed) return
        isReconcilingDisplays = true
        try {
            val secondary = if (isActivityStarted) {
                SecondaryDisplaySelector.findSecondaryDisplay(displayManager)
            } else {
                null
            }
            val assignment = DisplaySwapPlanner.resolve(
                swapScreens = launcherSettings.swapScreens,
                secondaryDisplayAvailable = secondary != null,
            )

            val secondaryMatched = DisplaySwapPlanner.isSecondaryAlreadyMatched(
                attachedDisplayId = attachedDisplayId,
                attachedRole = attachedSecondaryRole,
                isPresentationShowing = bottomPresentation?.isShowing == true,
                targetDisplayId = secondary?.displayId,
                targetRole = assignment.secondaryRole,
            )
            val primaryMatched = primaryRole == assignment.primaryRole && hasMountedPrimarySurface()

            if (primaryMatched && secondaryMatched) {
                return
            }

            activeInteractionHost?.let { host ->
                if (!host.isDestroyed) {
                    lastInteractionSnapshot = host.captureSnapshot()
                }
            }

            // Phase 1: Tear down any mismatched surfaces FIRST so two InteractionSurfaceHosts
            // (and their Filament renderers) are never alive at the same time.
            if (!secondaryMatched) {
                detachSecondaryDisplay()
            }
            if (!primaryMatched) {
                teardownPrimarySurface()
            }

            // Phase 2: Mount primary surface for the resolved role if needed.
            if (primaryRole != assignment.primaryRole || !hasMountedPrimarySurface()) {
                mountPrimarySurface(assignment.primaryRole)
            }

            // Phase 3: Mount secondary presentation if activity is started and secondary exists.
            if (isActivityStarted && secondary != null && assignment.secondaryRole != null) {
                val stillMatched = DisplaySwapPlanner.isSecondaryAlreadyMatched(
                    attachedDisplayId = attachedDisplayId,
                    attachedRole = attachedSecondaryRole,
                    isPresentationShowing = bottomPresentation?.isShowing == true,
                    targetDisplayId = secondary.displayId,
                    targetRole = assignment.secondaryRole,
                )
                if (!stillMatched) {
                    attachSecondaryPresentation(secondary, assignment.secondaryRole)
                }
            }
        } finally {
            isReconcilingDisplays = false
            syncStudioScreenshot()
        }
    }

    private fun hasMountedPrimarySurface(): Boolean = when (primaryRole) {
        DisplaySurfaceRole.STUDIO -> primaryStudioView != null && primaryContainer.childCount > 0
        DisplaySurfaceRole.INTERACTION -> primaryInteractionHost?.isDestroyed == false && primaryContainer.childCount > 0
        null -> false
    }

    private fun mountPrimarySurface(role: DisplaySurfaceRole) {
        teardownPrimarySurface()
        val match = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        val ui = launcherState.uiState.value
        when (role) {
            DisplaySurfaceRole.STUDIO -> {
                val studio = TopStudioView(this) { zone ->
                    launcherState.selectZone(zone)
                }
                primaryStudioView = studio
                primaryRole = DisplaySurfaceRole.STUDIO
                primaryContainer.addView(studio, match)
                studio.render(ui.activeConsoleId, ui.activeZone)
            }
            DisplaySurfaceRole.INTERACTION -> {
                val host = InteractionSurfaceHost(
                    context = this,
                    initialConsoleId = ui.activeConsoleId,
                    initialZone = ui.activeZone,
                    callbacks = InteractionCallbacks(
                        onLaunchGame = { launchGame(it) },
                        onSelectConsole = ::onSelectConsole,
                        onLaptopAction = ::onLaptopAction,
                        metadataStore = metadataStore,
                        onRescanLibrary = ::rescanLibraryAsync,
                    ),
                )
                primaryInteractionHost = host
                primaryRole = DisplaySurfaceRole.INTERACTION
                primaryContainer.addView(host.rootView, match)
                syncInteractionHost(host)
                if (isActivityStarted) {
                    host.onStart()
                }
            }
        }
    }

    private fun teardownPrimarySurface() {
        primaryInteractionHost?.let { host ->
            if (!host.isDestroyed) {
                lastInteractionSnapshot = host.captureSnapshot()
            }
            host.onDestroy()
        }
        primaryInteractionHost = null
        primaryStudioView = null
        primaryRole = null
        primaryContainer.removeAllViews()
    }

    private fun attachSecondaryPresentation(secondary: Display, role: DisplaySurfaceRole) {
        var created: BottomPresentation? = null
        runCatching {
            val presentation = BottomPresentation(
                outerContext = this,
                display = secondary,
                launcherState = launcherState,
                onLaunchGame = { launchGame(it) },
                onSelectConsole = ::onSelectConsole,
                onLaptopAction = ::onLaptopAction,
                metadataStore = metadataStore,
                onRescanLibrary = ::rescanLibraryAsync,
                role = role,
                onSelectZone = { zone -> launcherState.selectZone(zone) },
            )
            created = presentation
            presentation.show()
            bottomPresentation = presentation
            attachedDisplayId = secondary.displayId
            attachedSecondaryRole = role
            presentation.interactionHost?.let(::syncInteractionHost)
            val ui = launcherState.uiState.value
            presentation.renderStudio(ui.activeConsoleId, ui.activeZone)
            launcherState.setSecondaryDisplayConnected(true)
        }.onFailure {
            runCatching { created?.dismiss() }
            detachSecondaryDisplay()
        }
    }

    private fun syncStudioScreenshot() {
        val ui = launcherState.uiState.value
        val selected = activeShelfView?.controller?.selectedGame
        val details = if (ui.activeZone != StudioZone.PC && selected?.systemId?.folderName == ui.activeConsoleId) {
            gameDetails.load(selected.id)
        } else null
        activeTopStudioView?.showGameScreenshot(details)
    }

    private fun syncInteractionHost(host: InteractionSurfaceHost) {
        val ui = launcherState.uiState.value
        host.shelfView.onBrowse = ::showLibrary
        host.shelfView.onFilterModeChanged = { mode ->
            shelfStateStore.saveFilterMode(launcherState.uiState.value.activeConsoleId, mode)
        }
        host.shelfView.onSelectionChanged = { game ->
            if (game != null) {
                shelfStateStore.saveSelectedGameId(launcherState.uiState.value.activeConsoleId, game.id)
                feedback.selected(host.shelfView)
            }
            syncStudioScreenshot()
        }
        host.showZone(ui.activeZone)
        host.consoleSwitcherView.setActiveConsoleId(ui.activeConsoleId)
        val laptopDelta = lastInteractionSnapshot.laptopFocusedIndex - host.laptopZoneView.focusedIndex
        if (laptopDelta != 0) {
            host.laptopZoneView.moveFocus(laptopDelta)
        }
        syncInteractionLibrary(host, restoreConsoleState = true)
        host.laptopZoneView.setSwapScreensState(launcherSettings.swapScreens)
        syncWifiDropUi(host.laptopZoneView)
        lastTransferMessage?.let { host.laptopZoneView.setLastTransfer(it) }
    }

    private fun detachSecondaryDisplay() {
        bottomPresentation?.interactionHost?.let { host ->
            if (!host.isDestroyed) {
                lastInteractionSnapshot = host.captureSnapshot()
            }
        }
        runCatching { bottomPresentation?.dismiss() }
        bottomPresentation = null
        attachedDisplayId = null
        attachedSecondaryRole = null
        launcherState.setSecondaryDisplayConnected(false)
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
    companion object {
        internal var sessionClockFactory: (Context) -> SessionClock = { SessionClock.system(it) }
        internal var companionEnvironmentFactory: (MainActivity) -> CompanionEnvironment =
            { AndroidCompanionEnvironment(it) }
    }
}
