package dev.diptyk.launcher.launch

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.RetroArchProfile
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import java.io.File

object EmulatorLauncher {

    const val PKG_MOONLIGHT = "com.limelight"
    const val PKG_OBTAINIUM = "dev.imranr.obtainium"

    const val RETROARCH_PKG = RetroArchProfile.PACKAGE

    /**
     * Intent used by default, honoring a stored picker choice when [LaunchTargetResolver] accepts
     * it. With no override the generated intent is exactly the registry default.
     */
    fun buildIntent(context: Context, game: GameEntry): Intent =
        buildIntent(context, game, LaunchTargetResolver(context).resolve(game.systemId, game.id))

    internal fun buildIntent(
        context: Context,
        game: GameEntry,
        resolution: LaunchTargetResolver.Resolution,
    ): Intent {
        val intent = when (val target = resolution.target) {
            is LaunchTarget.Standalone -> Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(resolveUri(context, game.romFile), RomMimeTypes.forSystem(game.systemId))
                `package` = target.packageName
            }
            is LaunchTarget.RetroArchCore -> retroArchIntent(game, RetroArchProfile(target.coreId))
            null -> defaultIntent(context, game)
        }

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return intent
    }

    fun launch(context: Context, game: GameEntry): Result<Unit> {
        val resolution = LaunchTargetResolver(context).resolve(game.systemId, game.id)
        val intent = buildIntent(context, game, resolution)
        val resolved = context.packageManager.resolveActivity(intent, 0)
            ?: return Result.failure(IllegalStateException(missingMessage(game, resolution)))
        return runCatching {
            intent.component = ComponentName(resolved.activityInfo.packageName, resolved.activityInfo.name)
            context.startActivity(intent)
        }
    }

    /**
     * Launches a standalone Android app (e.g. Moonlight, Obtainium) via PackageManager
     * without hardcoding activity class names.
     */
    fun launchApp(context: Context, packageName: String): Result<Unit> {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return Result.failure(IllegalStateException("Application non installée : $packageName"))
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launchIntent)
        }
    }

    /** Human readable reason for a failed launch, including any picker choice that was ignored. */
    private fun missingMessage(
        game: GameEntry,
        resolution: LaunchTargetResolver.Resolution,
    ): String = buildString {
        val spec = SystemRegistry.specFor(game.systemId)
        append("Emulator not installed: ")
        when (val target = resolution.target) {
            is LaunchTarget.RetroArchCore -> append("${target.packageName} (${target.coreId})")
            is LaunchTarget.Standalone -> append(target.packageName)
            null -> append(spec.emulatorPackage)
        }
        resolution.diagnostics.firstOrNull()?.let { append(" · ").append(describe(it, spec.displayName)) }
    }

    private fun describe(diagnostic: LaunchTargetResolver.Diagnostic, systemName: String): String =
        when (diagnostic.problem) {
            LaunchTargetResolver.Problem.NOT_INSTALLED ->
                "${diagnostic.packageName} is not installed, override ignored"
            LaunchTargetResolver.Problem.NO_VIEW_HANDLER ->
                "${diagnostic.packageName} does not open $systemName ROMs, override ignored"
            LaunchTargetResolver.Problem.UNKNOWN_CORE ->
                "unknown RetroArch core ${diagnostic.coreId}, override ignored"
            LaunchTargetResolver.Problem.UNSUPPORTED_TARGET ->
                "${diagnostic.packageName} is not RetroArch, override ignored"
        }

    private fun defaultIntent(context: Context, game: GameEntry): Intent {
        val spec = SystemRegistry.specFor(game.systemId)
        val romPath = game.romFile.absolutePath
        val romUri = resolveUri(context, game.romFile)

        return when (game.systemId) {
            SystemId.GC, SystemId.WII -> Intent(Intent.ACTION_MAIN).apply {
                component = ComponentName(spec.emulatorPackage, "org.dolphinemu.dolphinemu.ui.main.MainActivity")
                putExtra("AutoStartFile", romPath)
            }
            SystemId.PS2 -> Intent(Intent.ACTION_MAIN).apply {
                component = ComponentName(spec.emulatorPackage, "kr.co.iefriends.pcsx2.activities.MainActivity")
                putExtra("bootPath", romPath)
                setDataAndType(romUri, "*/*")
            }
            SystemId.PSX -> Intent(Intent.ACTION_MAIN).apply {
                component = ComponentName(spec.emulatorPackage, "com.github.stenzek.duckstation.EmulationActivity")
                putExtra("bootPath", romPath)
                setDataAndType(romUri, "*/*")
            }
            SystemId.PSP -> Intent(Intent.ACTION_VIEW).apply {
                component = ComponentName(spec.emulatorPackage, "org.ppsspp.ppsspp.PpssppActivity")
                setDataAndType(romUri, "*/*")
            }
            SystemId.DREAMCAST -> Intent(Intent.ACTION_VIEW).apply {
                component = ComponentName(spec.emulatorPackage, "com.reicast.emulator.MainActivity")
                setDataAndType(romUri, "*/*")
            }
            SystemId.N3DS -> Intent(Intent.ACTION_VIEW).apply {
                component = ComponentName(spec.emulatorPackage, "org.citra.citra_emu.activities.EmulationActivity")
                setDataAndType(romUri, "*/*")
            }
            SystemId.NDS -> Intent(Intent.ACTION_VIEW).apply {
                component = ComponentName(spec.emulatorPackage, "me.magnum.melonds.ui.emulator.EmulatorActivity")
                putExtra("PATH", romPath)
                setDataAndType(romUri, "*/*")
            }
            SystemId.SWITCH -> Intent(Intent.ACTION_VIEW).apply {
                component = ComponentName(spec.emulatorPackage, "org.yuzu.yuzu_emu.activities.EmulationActivity")
                setDataAndType(romUri, "*/*")
            }
            SystemId.PSVITA -> Intent(Intent.ACTION_MAIN).apply {
                `package` = spec.emulatorPackage
                setDataAndType(romUri, "*/*")
            }
            else -> retroArchIntent(game, requireNotNull(spec.retroArch))
        }
    }

    private fun retroArchIntent(game: GameEntry, profile: RetroArchProfile): Intent = Intent(Intent.ACTION_MAIN).apply {
        component = ComponentName(RETROARCH_PKG, RetroArchProfile.ACTIVITY)
        putExtra("ROM", game.romFile.absolutePath)
        putExtra("LIBRETRO", profile.corePath)
        putExtra("CONFIGFILE", profile.configFile)
        putExtra("IME", profile.ime)
    }

    private fun resolveUri(context: Context, file: File): Uri {
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrElse {
            Uri.fromFile(file)
        }
    }
}
