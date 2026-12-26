package dev.diptyk.launcher.companion

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.WindowManager
import dev.diptyk.launcher.library.SystemId
import java.lang.ref.WeakReference
import java.util.UUID

/** Kind of companion surface hosted by the second panel. Guides and mirrored apps come later. */
enum class CompanionKind {
    JOURNAL,
}

/**
 * What a companion renders. Private text: it stays in this process, never in an Intent or a log.
 */
data class CompanionNote(val title: String, val body: String)

/**
 * One in-flight companion launch. [nonce] is an opaque random value that only identifies *this*
 * launch: it is unique across process restarts and encodes no game, path or note content.
 */
data class CompanionLaunch(val nonce: String, val kind: CompanionKind, val note: CompanionNote)

/** Hook a visible companion surface registers so the launcher can close it. */
fun interface CompanionCloser {
    fun closeCompanion()
}

/**
 * In-process ownership of the one companion surface: who may show a launch, and which launch a
 * surface arriving late belongs to.
 *
 * A surface may only claim the launch carrying its own [CompanionLaunch.nonce], so an Intent
 * delivered after its launch was cancelled, replaced or lost to process death can never render a
 * newer note, and never clears the newer launch on its way out.
 */
class CompanionSession(
    private val nonceSource: () -> String = { UUID.randomUUID().toString() },
) {
    private var active: CompanionLaunch? = null
    private var surface: WeakReference<CompanionCloser>? = null

    /** Starts a launch, closing the surface it replaces, and returns it with a fresh nonce. */
    @Synchronized
    fun open(kind: CompanionKind, note: CompanionNote): CompanionLaunch {
        val replaced = takeSurfaceLocked()
        replaced?.closeCompanion()
        val launch = CompanionLaunch(nonceSource(), kind, note)
        active = launch
        return launch
    }

    @Synchronized
    fun current(): CompanionLaunch? = active

    /**
     * Hands [closer] the active launch when [nonce] belongs to it, otherwise null. A launch has at
     * most one live surface: a second window claiming the same launch is refused.
     */
    @Synchronized
    fun claim(nonce: String, closer: CompanionCloser): CompanionLaunch? {
        val launch = active ?: return null
        if (nonce.isEmpty() || nonce != launch.nonce) return null
        val owner = surface?.get()
        if (owner != null && owner !== closer) return null
        surface = WeakReference(closer)
        return launch
    }

    /** Clears the session only when [launch] is still the active one. */
    @Synchronized
    fun release(launch: CompanionLaunch?) {
        if (launch == null || active !== launch) return
        active = null
        surface?.clear()
        surface = null
    }

    /** Invalidates the launch and closes the visible surface. */
    @Synchronized
    fun close() {
        val replaced = takeSurfaceLocked()
        replaced?.closeCompanion()
    }

    private fun takeSurfaceLocked(): CompanionCloser? {
        val visible = surface?.get()
        active = null
        surface?.clear()
        surface = null
        return visible
    }

    companion object {
        private val shared = CompanionSession()

        fun shared(): CompanionSession = shared

        /** Simulates a process restart: nothing an earlier launch left in memory survives. */
        internal fun clearForTest() = shared.close()
    }
}

/**
 * Per-game second-screen opt-in. Off by default, device-local, and kept in its own preferences
 * file that the settings backup does not cover.
 */
class CompanionOptIn(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun isEnabled(gameId: String): Boolean = prefs.getBoolean(KEY_PREFIX + gameId, false)

    fun setEnabled(gameId: String, enabled: Boolean) {
        val editor = prefs.edit()
        if (enabled) editor.putBoolean(KEY_PREFIX + gameId, true) else editor.remove(KEY_PREFIX + gameId)
        editor.apply()
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "diptyk_companion_opt_in"
        private const val KEY_PREFIX = "companion:"
    }
}

/** Which games may show a companion, and on which physical panel. */
object CompanionPolicy {

    /** The built-in second panel of the Thor; no other and no external display is used. */
    const val COMPANION_DISPLAY_ID = 4

    /** Dual-screen systems already use both panels for their own two screens. */
    val EXCLUDED_SYSTEMS: Set<SystemId> = setOf(SystemId.NDS, SystemId.N3DS)

    fun supports(systemId: SystemId): Boolean = systemId !in EXCLUDED_SYSTEMS

    /** System of a [dev.diptyk.launcher.library.GameEntry.id] (`<system folder>:<name>`). */
    fun systemOf(gameId: String): SystemId? = SystemId.entries.firstOrNull { system ->
        gameId.startsWith(system.folderName + ":")
    }

    fun supportsGame(gameId: String): Boolean = systemOf(gameId)?.let(::supports) ?: false
}

/**
 * Display hosting this activity's window, or null when the platform reports none. Read from the
 * window manager so an activity hosted on the second panel answers that panel's ID.
 */
@Suppress("DEPRECATION")
internal fun Activity.windowDisplayId(): Int? =
    (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.displayId

/** Why a launch did not show a companion. */
enum class CompanionSkip {
    NOT_OPTED_IN,
    BLANK_NOTE,
    SYSTEM_EXCLUDED,
    LAUNCHER_NOT_ON_DISPLAY_0,
    DISPLAY_UNAVAILABLE,
    START_FAILED,
}

/** Everything the gate needs about one launch, gathered where the game is launched. */
class CompanionRequest(
    val title: String,
    val systemId: SystemId,
    val optedIn: Boolean,
    private val noteText: () -> String,
) {
    /** Read the journal only after the player opts in. */
    fun note(): String = noteText()
}

sealed interface CompanionOutcome {
    data class Shown(val launch: CompanionLaunch) : CompanionOutcome

    data class Skipped(val reason: CompanionSkip) : CompanionOutcome
}

/**
 * Display facts the gate depends on, injectable so the rules are testable without a device.
 *
 * [startCompanion] receives the launch nonce; it must not receive note text.
 */
interface CompanionEnvironment {
    /** Display hosting the launcher window, or null when the platform does not report one. */
    fun launcherDisplayId(): Int?

    /** Whether [displayId] is the attached built-in panel and may host our activity. */
    fun companionDisplayAvailable(displayId: Int): Boolean

    /** Starts the companion activity on [displayId]; false when the platform refused. */
    fun startCompanion(displayId: Int, nonce: String): Boolean
}

/**
 * Real display facts: the launcher must be on display 0 and the companion on the built-in panel.
 *
 * Every gate fails closed: a missing service, a refusal or a platform exception all mean "no
 * companion", never "probably fine".
 */
class AndroidCompanionEnvironment(private val activity: Activity) : CompanionEnvironment {

    override fun launcherDisplayId(): Int? = activity.windowDisplayId()

    override fun companionDisplayAvailable(displayId: Int): Boolean {
        if (displayId != CompanionPolicy.COMPANION_DISPLAY_ID) return false
        val display = activity.getSystemService(DisplayManager::class.java)?.getDisplay(displayId)
            ?: return false
        if (!display.isValid) return false
        if (!activity.packageManager.hasSystemFeature(
                PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS,
            )
        ) {
            return false
        }
        val manager = activity.getSystemService(ActivityManager::class.java) ?: return false
        return try {
            manager.isActivityStartAllowedOnDisplay(
                activity,
                displayId,
                GameCompanionActivity.launchIntent(activity, ""),
            )
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun startCompanion(displayId: Int, nonce: String): Boolean = runCatching {
        activity.startActivity(
            GameCompanionActivity.launchIntent(activity, nonce),
            GameCompanionActivity.launchOptions(displayId),
        )
        true
    }.getOrDefault(false)
}

/**
 * Decides whether a launch shows a companion and starts it on the second panel.
 *
 * The launcher requests the companion first and starts the emulator last. If the game fails
 * to start, the launcher cancels any pending or visible companion.
 */
class CompanionLauncher(
    private val environment: CompanionEnvironment,
    private val session: CompanionSession = CompanionSession.shared(),
) {

    fun show(request: CompanionRequest): CompanionOutcome {
        // Opt-in first: a game that never asked for a companion never has its note loaded.
        if (!request.optedIn) return skipped(CompanionSkip.NOT_OPTED_IN)
        val note = request.note()
        val skip = skipReason(note, request)
        if (skip != null) return skipped(skip)
        val launch = session.open(CompanionKind.JOURNAL, CompanionNote(request.title, note))
        val started = runCatching {
            environment.startCompanion(CompanionPolicy.COMPANION_DISPLAY_ID, launch.nonce)
        }.getOrDefault(false)
        if (!started) {
            session.release(launch)
            return skipped(CompanionSkip.START_FAILED)
        }
        return CompanionOutcome.Shown(launch)
    }

    fun close() = session.close()

    /** No companion may outlive a launch it does not belong to (switch, rollback, cancel). */
    private fun skipped(reason: CompanionSkip): CompanionOutcome {
        session.close()
        return CompanionOutcome.Skipped(reason)
    }

    private fun skipReason(note: String, request: CompanionRequest): CompanionSkip? = when {
        note.isBlank() -> CompanionSkip.BLANK_NOTE
        !CompanionPolicy.supports(request.systemId) -> CompanionSkip.SYSTEM_EXCLUDED
        environment.launcherDisplayId() != Display.DEFAULT_DISPLAY ->
            CompanionSkip.LAUNCHER_NOT_ON_DISPLAY_0
        !environment.companionDisplayAvailable(CompanionPolicy.COMPANION_DISPLAY_ID) ->
            CompanionSkip.DISPLAY_UNAVAILABLE
        else -> null
    }
}
