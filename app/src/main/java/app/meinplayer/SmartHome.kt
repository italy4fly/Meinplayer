package app.meinplayer

import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.widget.Toast
import androidx.core.content.ContextCompat

/** Die Taste „Zuhause“: hinüber zu Google Home und von selbst wieder zurück. */
object SmartHome {
    const val PACKAGE = "com.google.android.apps.chromecast.app"
    private var waiting: BroadcastReceiver? = null

    fun open(activity: Activity) {
        val keyguard = activity.getSystemService(KeyguardManager::class.java)
        // Die Fernbedienung liegt über der Displaysperre, Google Home nicht: Erst entsperren, sonst passiert scheinbar nichts.
        if (keyguard.isKeyguardLocked) keyguard.requestDismissKeyguard(activity, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = start(activity)
        }) else start(activity)
    }

    private fun start(activity: Activity) {
        val app = activity.packageManager.getLaunchIntentForPackage(PACKAGE)
        val store = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$PACKAGE")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (app == null) Toast.makeText(activity, "Installiere zuerst die App Google Home.", Toast.LENGTH_LONG).show()
        runCatching { activity.startActivity(app ?: store) }
            .onSuccess { returnWhenScreenTurnsOff(activity.applicationContext) }
            .onFailure { Toast.makeText(activity, "Google Home lässt sich nicht öffnen.", Toast.LENGTH_LONG).show() }
    }

    /** Wer das Gerät weglegt und später wieder aufnimmt, will die Fernbedienung sehen und nicht mehr Google Home. */
    private fun returnWhenScreenTurnsOff(context: Context) {
        if (waiting != null || !HomeRole.held(context)) return
        waiting = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                back(context)
                runCatching { context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }.also { ContextCompat.registerReceiver(context, it, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED) }
    }

    /** Die Fernbedienung ist wieder da. */
    fun back(context: Context) {
        waiting?.let { context.applicationContext.unregisterReceiver(it) }
        waiting = null
    }
}
