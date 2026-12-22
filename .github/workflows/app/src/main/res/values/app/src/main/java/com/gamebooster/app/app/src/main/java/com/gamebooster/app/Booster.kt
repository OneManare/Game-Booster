package com.gamebooster.app

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class AppEntry(val label: String, val pkg: String, val isGame: Boolean)

object Booster {

    private const val PREFS = "booster"
    private const val KEY_PREV_FILTER = "prev_filter"
    private const val KEY_ACTIVE = "game_mode_active"

    // ---------- Permisos ----------

    fun hasDndAccess(ctx: Context): Boolean =
        nm(ctx).isNotificationPolicyAccessGranted

    fun hasOverlay(ctx: Context): Boolean =
        Settings.canDrawOverlays(ctx)

    // ---------- Silenciar notificaciones ----------

    fun enableSilence(ctx: Context): Boolean {
        if (!hasDndAccess(ctx)) return false
        val prefs = prefs(ctx)
        if (!prefs.getBoolean(KEY_ACTIVE, false)) {
            prefs.edit().putInt(KEY_PREV_FILTER, nm(ctx).currentInterruptionFilter).apply()
        }
        nm(ctx).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
        return true
    }

    fun restoreSilence(ctx: Context) {
        if (!hasDndAccess(ctx)) return
        val prev = prefs(ctx).getInt(KEY_PREV_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL)
        nm(ctx).setInterruptionFilter(
            if (prev == NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
                NotificationManager.INTERRUPTION_FILTER_ALL
            else prev
        )
    }

    fun isGameModeActive(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_ACTIVE, false)

    fun setGameMode(ctx: Context, active: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_ACTIVE, active).apply()
    }

    // ---------- Apps instaladas ----------

    fun launchableApps(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.applicationInfo }
            .filter { it.packageName != ctx.packageName }
            .distinctBy { it.packageName }
            .map { info ->
                AppEntry(
                    label = pm.getApplicationLabel(info).toString(),
                    pkg = info.packageName,
                    isGame = info.category == ApplicationInfo.CATEGORY_GAME,
                )
            }
            .sortedWith(compareByDescending<AppEntry> { it.isGame }.thenBy { it.label.lowercase() })
    }

    // ---------- Liberar RAM ----------

    suspend fun freeMemory(ctx: Context, keepPackage: String? = null): Long =
        withContext(Dispatchers.Default) {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

            fun available(): Long {
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                return mi.availMem
            }

            val before = available()
            launchableApps(ctx)
                .filter { it.pkg != keepPackage }
                .forEach { am.killBackgroundProcesses(it.pkg) }
            delay(800)
            ((available() - before) / (1024 * 1024)).coerceAtLeast(0)
        }

    // ---------- Caché propia ----------

    fun cleanOwnCache(ctx: Context): Long {
        val dirs = listOfNotNull(ctx.cacheDir, ctx.externalCacheDir)
        val bytes = dirs.sumOf { dir ->
            dir.walkBottomUp().filter { it.isFile }.sumOf { f ->
                val size = f.length()
                if (f.delete()) size else 0L
            }
        }
        return bytes / (1024 * 1024)
    }

    private fun nm(ctx: Context) =
        ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
