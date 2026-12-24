package dev.diptyk.launcher.launch

/**
 * One launchable emulator choice. Targets only ever describe a package from an allowlist or a
 * package surfaced by [EligibleEmulatorFinder]; activity class names are never carried around, so
 * no stored string can point the launcher at an arbitrary component.
 */
sealed interface LaunchTarget {

    val packageName: String

    /** A standalone emulator that declares `ACTION_VIEW` for ROM content URIs. */
    data class Standalone(override val packageName: String) : LaunchTarget

    /** RetroArch, booting one core of the [RetroArchCores] catalog. */
    data class RetroArchCore(
        override val packageName: String,
        val coreId: String,
    ) : LaunchTarget
}
