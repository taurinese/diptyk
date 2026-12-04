package dev.diptyk.launcher.launch

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import java.io.File

object EmulatorLauncher {

    const val PKG_MOONLIGHT = "com.limelight"
    const val PKG_OBTAINIUM = "dev.imranr.obtainium"

    private const val RETROARCH_PKG = "com.retroarch.aarch64"
    private const val RETROARCH_CFG = "/sdcard/Android/data/com.retroarch.aarch64/files/retroarch.cfg"
    private const val RETROARCH_CORES_DIR = "/data/user/0/com.retroarch.aarch64/cores"

    fun buildIntent(context: Context, game: GameEntry): Intent {
        val spec = SystemRegistry.specFor(game.systemId)
        val romPath = game.romFile.absolutePath
        val romUri = resolveUri(context, game.romFile)

        val intent = when (game.systemId) {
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
            else -> Intent(Intent.ACTION_MAIN).apply {
                component = ComponentName(RETROARCH_PKG, "com.retroarch.browser.retroactivity.RetroActivityFuture")
                putExtra("ROM", romPath)
                putExtra("LIBRETRO", "$RETROARCH_CORES_DIR/${spec.libretroCore.orEmpty()}")
                putExtra("CONFIGFILE", RETROARCH_CFG)
                putExtra("IME", "com.android.inputmethod.latin/.LatinIME")
            }
        }

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return intent
    }

    fun launch(context: Context, game: GameEntry): Result<Unit> {
        val intent = buildIntent(context, game)
        val resolved = context.packageManager.resolveActivity(intent, 0)
            ?: return Result.failure(IllegalStateException("Emulator not installed: ${SystemRegistry.specFor(game.systemId).emulatorPackage}"))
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

    private fun resolveUri(context: Context, file: File): Uri {
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrElse {
            Uri.fromFile(file)
        }
    }
}
