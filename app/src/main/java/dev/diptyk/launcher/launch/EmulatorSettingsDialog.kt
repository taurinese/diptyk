package dev.diptyk.launcher.launch

import android.app.Activity
import android.app.AlertDialog
import android.view.KeyEvent
import android.widget.Button
import android.widget.Toast
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry

/**
 * Emulator and RetroArch core picker for one system or one game.
 *
 * Rows come from [LaunchTargetResolver.options]: the registry default, then the apps installed on
 * the device that can open this system's ROM content URIs, then the RetroArch cores of the closed
 * catalog. Unavailable rows stay visible so the reason a choice will not work is explicit, and a
 * stored choice that is no longer valid is reported instead of being followed silently.
 */
class EmulatorSettingsDialog(
    private val activity: Activity,
    private val systemId: SystemId,
    private val game: GameEntry? = null,
    private val store: LaunchOverrideStore = LaunchOverrideStore(activity),
    private val resolver: LaunchTargetResolver = LaunchTargetResolver(activity, store),
) {
    private val french = activity.resources.configuration.locales[0].language == "fr"
    private val spec = SystemRegistry.specFor(systemId)
    private var options: List<LaunchTargetResolver.Option> = emptyList()
    private var dialog: AlertDialog? = null

    fun show(): AlertDialog {
        options = resolver.options(systemId)
        val current = currentChoice()
        val view = AlertDialog.Builder(activity)
            .setTitle(title() + "\n" + message())
            .setItems(options.map { rowLabel(it, current) }.toTypedArray()) { _, position -> choose(position) }
            .setNeutralButton(tr("Effacer", "Clear"), null)
            .setNegativeButton(android.R.string.cancel, null)
            .setOnKeyListener { _, keyCode, event ->
                event.action == KeyEvent.ACTION_DOWN && handleKey(keyCode)
            }
            .create()
        view.show()
        view.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { clearOverride() }
        dialog = view
        return view
    }

    /** Applies the row at [position]; shared by taps, D-pad and tests. */
    internal fun choose(position: Int) {
        val option = options.getOrNull(position) ?: return
        val target = option.target
        if (target != null && !option.available) {
            toast(
                tr(
                    "Non installé : ${packageOf(option)}",
                    "Not installed: ${packageOf(option)}",
                ),
            )
            return
        }
        when {
            target == null -> store.clear(systemId, game?.id)
            game != null -> store.selectGame(game.id, target)
            else -> store.selectSystem(systemId, target)
        }
        toast(
            if (target == null) {
                tr("Émulateur par défaut rétabli", "Default emulator restored")
            } else {
                tr("${option.label} sélectionné", "${option.label} selected")
            },
        )
        dialog?.dismiss()
    }

    internal fun clearOverride() {
        store.clear(systemId, game?.id)
        toast(tr("Émulateur par défaut rétabli", "Default emulator restored"))
        dialog?.dismiss()
    }

    /** Controller mapping: B closes the sheet, A activates the focused row or button. */
    internal fun handleKey(keyCode: Int): Boolean {
        val view = dialog ?: return false
        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                view.dismiss()
                true
            }
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                val focused = view.currentFocus
                when {
                    focused is Button -> {
                        focused.performClick()
                        true
                    }
                    options.isNotEmpty() -> {
                        val row = (view.listView?.selectedItemPosition ?: 0).coerceIn(options.indices)
                        choose(row)
                        true
                    }
                    else -> false
                }
            }
            else -> false
        }
    }

    private fun title(): String = if (game != null) {
        tr("Émulateur · ${game.title}", "Emulator · ${game.title}")
    } else {
        tr("Émulateur · ${spec.displayName}", "Emulator · ${spec.displayName}")
    }

    private fun message(): String {
        val lines = mutableListOf<String>()
        resolver.resolve(systemId, game?.id).diagnostics.firstOrNull()?.let { lines += describe(it) }
        if (!resolver.installedDefault(systemId)) {
            lines += tr(
                "${spec.emulatorPackage} n'est pas installé : les jeux de cette console ne démarreront pas tant qu'aucun émulateur compatible n'est choisi.",
                "${spec.emulatorPackage} is not installed: this system's games will not start until a compatible emulator is chosen.",
            )
        }
        lines += if (game != null) {
            tr("Ce choix ne concerne que ce jeu.", "This choice applies to this game only.")
        } else {
            tr("Ce choix s'applique à toute la console.", "This choice applies to the whole system.")
        }
        return lines.joinToString("\n")
    }

    private fun describe(diagnostic: LaunchTargetResolver.Diagnostic): String = when (diagnostic.problem) {
        LaunchTargetResolver.Problem.NOT_INSTALLED -> tr(
            "${diagnostic.packageName} n'est plus installé : choix ignoré.",
            "${diagnostic.packageName} is no longer installed: choice ignored.",
        )
        LaunchTargetResolver.Problem.NO_VIEW_HANDLER -> tr(
            "${diagnostic.packageName} n'ouvre plus les ROMs ${spec.displayName} : choix ignoré.",
            "${diagnostic.packageName} no longer opens ${spec.displayName} ROMs: choice ignored.",
        )
        LaunchTargetResolver.Problem.UNKNOWN_CORE -> tr(
            "Core RetroArch inconnu (${diagnostic.coreId}) : choix ignoré.",
            "Unknown RetroArch core (${diagnostic.coreId}): choice ignored.",
        )
        LaunchTargetResolver.Problem.UNSUPPORTED_TARGET -> tr(
            "${diagnostic.packageName} n'est pas RetroArch : choix ignoré.",
            "${diagnostic.packageName} is not RetroArch: choice ignored.",
        )
    }

    private fun rowLabel(option: LaunchTargetResolver.Option, current: LaunchTarget?): String {
        val marker = if (option.target == current) "●  " else "○  "
        val body = when (val target = option.target) {
            null -> tr("Par défaut · ", "Default · ") + option.label
            is LaunchTarget.Standalone -> "${option.label} · ${target.packageName}"
            is LaunchTarget.RetroArchCore -> option.label
        }
        val missing = if (option.available) {
            ""
        } else {
            tr(" (non installé : ${packageOf(option)})", " (not installed: ${packageOf(option)})")
        }
        return marker + body + missing
    }

    private fun packageOf(option: LaunchTargetResolver.Option): String =
        option.target?.packageName ?: spec.emulatorPackage

    private fun currentChoice(): LaunchTarget? =
        game?.let { store.gameOverride(it.id) } ?: store.systemOverride(systemId)

    private fun toast(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }

    private fun tr(fr: String, en: String) = if (french) fr else en
}
