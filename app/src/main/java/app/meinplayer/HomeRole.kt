package app.meinplayer

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/** Startbildschirm des Geräts sein: Nur so erscheint eine App zuverlässig von selbst, sobald das Gerät entsperrt wird. */
object HomeRole {
    fun held(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 29) context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
        else context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == context.packageName

    /** Androids eigene Rückfrage; vor Android 10 und nach zweimaligem Ablehnen gibt es nur die Einstellungen. */
    fun request(context: Context): Intent? =
        if (Build.VERSION.SDK_INT >= 29) context.getSystemService(RoleManager::class.java).takeIf { it.isRoleAvailable(RoleManager.ROLE_HOME) }?.createRequestRoleIntent(RoleManager.ROLE_HOME)
        else null

    fun openSettings(context: Context) = open(context, Settings.ACTION_HOME_SETTINGS)

    fun open(context: Context, action: String) {
        runCatching { context.startActivity(Intent(action)) }.onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
    }
}
