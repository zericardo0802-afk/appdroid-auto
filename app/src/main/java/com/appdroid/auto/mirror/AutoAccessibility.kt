package com.appdroid.auto.mirror

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Liga o "toque pela central" sozinho, sem passar pela tela de Acessibilidade.
 * Só funciona se a permissão WRITE_SECURE_SETTINGS tiver sido liberada uma vez via ADB:
 *   adb shell pm grant com.appdroid.auto android.permission.WRITE_SECURE_SETTINGS
 * Sem ela, o Android exige que o usuário ligue o serviço manualmente.
 */
object AutoAccessibility {

    fun canAutoEnable(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    /** Devolve true se o serviço ficou (ou já estava) ligado. */
    fun ensureEnabled(context: Context): Boolean {
        if (TouchService.isEnabledInSettings(context)) return true
        if (!canAutoEnable(context)) return false
        return try {
            val me = "${context.packageName}/${TouchService::class.java.name}"
            val cr = context.contentResolver
            val current = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val list = current?.split(':')?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
            if (list.none { it.equals(me, ignoreCase = true) }) list += me
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.joinToString(":"))
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        } catch (e: Exception) {
            false
        }
    }
}
