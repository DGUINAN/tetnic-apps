package io.vogsphere.tetnic.wallet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Runs only while an agent is answering. Android cuts the connections of an app that is not on the screen; with this
 * service the answer keeps coming while the person looks at another app. It does nothing itself.
 */
class AnswerService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Answers being written", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("${intent?.getStringExtra(WHO) ?: "The agent"} is answering").setContentIntent(open).setOngoing(true).build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(1, note)
        } catch (_: RuntimeException) { stopSelf() }   // the system refuses it; the answer still comes while the app is on the screen
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "answers"
        private const val WHO = "who"

        fun begin(context: Context, who: String) {
            runCatching { context.startService(Intent(context, AnswerService::class.java).putExtra(WHO, who)) }
        }

        fun end(context: Context) { context.stopService(Intent(context, AnswerService::class.java)) }
    }
}
