package dev.diptyk.launcher.launch

import android.content.Context
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry

/**
 * Turns the stored picker choice into the launch target actually used, and explains every case
 * where a stored choice is distrusted instead of being followed.
 *
 * A standalone choice is accepted only if the app is installed *and* still declares an
 * `ACTION_VIEW` handler for the system's ROM type; a RetroArch choice only if RetroArch is
 * installed *and* the core belongs to [RetroArchCores]. Anything else falls back to the registry
 * default with a [Diagnostic], which keeps a stale or tampered preference from hijacking a launch.
 */
class LaunchTargetResolver(
    private val context: Context,
    private val store: LaunchOverrideStore = LaunchOverrideStore(context),
    private val finder: EligibleEmulatorFinder = EligibleEmulatorFinder(context),
) {

    enum class Source { DEFAULT, SYSTEM_OVERRIDE, GAME_OVERRIDE }

    enum class Problem { NOT_INSTALLED, NO_VIEW_HANDLER, UNKNOWN_CORE, UNSUPPORTED_TARGET }

    data class Diagnostic(
        val problem: Problem,
        val packageName: String,
        val coreId: String? = null,
    )

    /** One picker row. A null [target] is the registry default. */
    data class Option(
        val target: LaunchTarget?,
        val label: String,
        val available: Boolean,
    )

    data class Resolution(
        val target: LaunchTarget?,
        val source: Source,
        val diagnostics: List<Diagnostic> = emptyList(),
    )

    fun resolve(systemId: SystemId, gameId: String? = null): Resolution {
        val diagnostics = mutableListOf<Diagnostic>()

        val gameOverride = gameId?.let { store.gameOverride(it) }
        if (gameOverride != null) {
            val diagnostic = diagnose(gameOverride, systemId)
            if (diagnostic == null) return Resolution(gameOverride, Source.GAME_OVERRIDE)
            diagnostics += diagnostic
        }

        val systemOverride = store.systemOverride(systemId)
        if (systemOverride != null) {
            val diagnostic = diagnose(systemOverride, systemId)
            if (diagnostic == null) return Resolution(systemOverride, Source.SYSTEM_OVERRIDE, diagnostics)
            diagnostics += diagnostic
        }

        return Resolution(null, Source.DEFAULT, diagnostics)
    }

    /** Null when [target] may be launched for [systemId], otherwise why it must be ignored. */
    fun diagnose(target: LaunchTarget, systemId: SystemId): Diagnostic? = when (target) {
        is LaunchTarget.Standalone -> when {
            !LaunchOverrideStore.isValidPackageName(target.packageName) ->
                diagnostic(target, Problem.NOT_INSTALLED)
            !isInstalled(target.packageName) ->
                diagnostic(target, Problem.NOT_INSTALLED)
            !finder.handlesRomView(systemId, target.packageName) ->
                diagnostic(target, Problem.NO_VIEW_HANDLER)
            else -> null
        }
        is LaunchTarget.RetroArchCore -> when {
            !LaunchOverrideStore.isValidPackageName(target.packageName) ->
                diagnostic(target, Problem.NOT_INSTALLED)
            target.packageName != EmulatorLauncher.RETROARCH_PKG ->
                diagnostic(target, Problem.UNSUPPORTED_TARGET)
            !RetroArchCores.isKnown(target.coreId) ->
                diagnostic(target, Problem.UNKNOWN_CORE)
            !isInstalled(target.packageName) ->
                diagnostic(target, Problem.NOT_INSTALLED)
            else -> null
        }
    }

    /** Rows for the picker, default first, then installed eligible apps, then RetroArch cores. */
    fun options(systemId: SystemId): List<Option> {
        val spec = SystemRegistry.specFor(systemId)
        val retroArchInstalled = isInstalled(EmulatorLauncher.RETROARCH_PKG)

        val rows = mutableListOf(Option(null, spec.emulatorLabel, isInstalled(spec.emulatorPackage)))

        finder.find(systemId)
            .filter { it.packageName != spec.emulatorPackage && it.packageName != EmulatorLauncher.RETROARCH_PKG }
            .forEach { rows += Option(LaunchTarget.Standalone(it.packageName), it.label, available = true) }

        RetroArchCores.coresFor(systemId).forEach {
            rows += Option(
                LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, it.id),
                it.label,
                available = retroArchInstalled,
            )
        }

        return rows
    }

    private fun isInstalled(packageName: String): Boolean = runCatching {
        context.packageManager.getApplicationInfo(packageName, 0)
        true
    }.getOrDefault(false)

    fun installedDefault(systemId: SystemId): Boolean =
        isInstalled(SystemRegistry.specFor(systemId).emulatorPackage)

    private fun diagnostic(target: LaunchTarget, problem: Problem) = Diagnostic(
        problem = problem,
        packageName = target.packageName,
        coreId = (target as? LaunchTarget.RetroArchCore)?.coreId,
    )
}
