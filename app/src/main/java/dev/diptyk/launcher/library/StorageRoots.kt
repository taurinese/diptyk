package dev.diptyk.launcher.library

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.Settings
import android.widget.EditText
import android.widget.Toast
import java.io.File

class StorageRoots(context: Context) {
    private val prefs = context.getSharedPreferences("library_roots", Context.MODE_PRIVATE)

    fun roots() = prefs.getString("paths", "/sdcard/ROMs")!!.lines().map(::File)

    fun save(paths: List<String>): Boolean {
        val folders = paths.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (folders.isEmpty() || folders.any { !File(it).isAbsolute || it == "/" || '\n' in it }) return false
        prefs.edit().putString("paths", folders.joinToString("\n")).apply()
        return true
    }

    fun hasAccess(): Boolean = try {
        Environment.isExternalStorageManager()
    } catch (_: IndexOutOfBoundsException) {
        false // The device can temporarily report no storage volumes.
    }

    fun guide(activity: Activity) {
        if (!hasAccess() && !prefs.getBoolean("guided", false)) {
            prefs.edit().putBoolean("guided", true).apply()
            requestAccess(activity)
        }
    }

    private fun requestAccess(activity: Activity) {
        AlertDialog.Builder(activity)
            .setTitle("Accéder aux jeux")
            .setMessage("Pour lire les ROMs et recevoir des fichiers, autorise l’accès aux fichiers. Tu pourras revenir dans les outils du laptop à tout moment.")
            .setNegativeButton("Plus tard", null)
            .setPositiveButton("Paramètres") { _, _ ->
                runCatching {
                    activity.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${activity.packageName}")))
                }.recoverCatching {
                    activity.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }.onFailure { Toast.makeText(activity, "Paramètres indisponibles", Toast.LENGTH_LONG).show() }
            }.show()
    }

    fun edit(activity: Activity, onSave: () -> Unit) {
        if (!hasAccess()) return requestAccess(activity)
        val volumes = activity.getSystemService(StorageManager::class.java).storageVolumes
            .filter { it.isRemovable }.mapNotNull { it.directory?.resolve("ROMs")?.path }
        val input = EditText(activity).apply {
            minLines = 3
            setText(roots().joinToString("\n"))
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Dossiers de jeux")
            .setMessage("Un chemin par ligne, contenant les dossiers des consoles. Wi-Fi Drop écrit dans /sdcard/ROMs.")
            .setView(input)
            .setPositiveButton("Enregistrer", null)
            .setNegativeButton("Annuler", null)
            .apply { if (volumes.isNotEmpty()) setNeutralButton("+ microSD", null) }
            .show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            input.setText((input.text.lines() + volumes).distinct().joinToString("\n"))
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (save(input.text.lines())) {
                dialog.dismiss()
                onSave()
            } else input.error = "Indique un chemin absolu par ligne."
        }
    }
}
