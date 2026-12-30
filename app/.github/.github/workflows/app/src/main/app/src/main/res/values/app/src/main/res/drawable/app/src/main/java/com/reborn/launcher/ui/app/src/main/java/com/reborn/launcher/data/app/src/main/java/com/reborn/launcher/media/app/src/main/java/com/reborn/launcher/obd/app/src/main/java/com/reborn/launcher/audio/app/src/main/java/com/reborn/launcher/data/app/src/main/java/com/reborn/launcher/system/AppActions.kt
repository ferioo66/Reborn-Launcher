package com.reborn.launcher.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.provider.Settings
import android.widget.Toast

object AppActions {
    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        Toast.makeText(context, "Not available on this unit", Toast.LENGTH_SHORT).show()
        false
    }

    private fun launcherApps(context: Context): List<ResolveInfo> =
        context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        )

    private fun findByLabel(context: Context, vararg labels: String): String? =
        launcherApps(context).firstOrNull { info ->
            val label = info.loadLabel(context.packageManager).toString()
            labels.any { label.equals(it, ignoreCase = true) }
        }?.activityInfo?.packageName

    private fun launchPackage(context: Context, name: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(name) ?: return false
        return start(context, intent)
    }

    fun openCarPlay(context: Context, configured: String) {
        val name = configured.trim().ifEmpty { findByLabel(context, "DiPlay") }
        if (name == null || !launchPackage(context, name)) {
            Toast.makeText(context, "CarPlay app not found. Set its package in Settings.", Toast.LENGTH_LONG).show()
        }
    }

    fun openPhone(context: Context) {
        val name = findByLabel(context, "Bluetooth", "BT Phone", "Bluetooth Phone", "Phone")
        if (name == null || !launchPackage(context, name)) start(context, Intent(Intent.ACTION_DIAL))
    }

    fun openMusic(context: Context) {
        val name = findByLabel(context, "Music", "Music Player")
        if (name == null || !launchPackage(context, name)) {
            start(context, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
        }
    }

    fun openHomePicker(context: Context) {
        start(context, Intent(Settings.ACTION_HOME_SETTINGS))
    }

    fun openSystemSettings(context: Context) {
        start(context, Intent(Settings.ACTION_SETTINGS))
    }

    fun openBluetoothSettings(context: Context) {
        start(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    fun openNotificationAccess(context: Context) {
        start(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openStockLauncher(context: Context) {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val other = context.packageManager.queryIntentActivities(home, 0)
            .map { it.activityInfo }
            .firstOrNull { it.packageName != context.packageName && it.packageName != "com.android.settings" }
        if (other == null) {
            openSystemSettings(context)
        } else {
            start(context, home.setComponent(ComponentName(other.packageName, other.name)))
        }
    }
}
