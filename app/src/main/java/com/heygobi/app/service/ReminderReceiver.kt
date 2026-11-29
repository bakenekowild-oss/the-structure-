package com.heygobi.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.heygobi.app.R
import com.heygobi.app.audio.TtsEngine
import com.heygobi.app.ui.MainActivity

/**
 * Fires a voice reminder set with "remind me ..." (v1.5.0, ported from
 * the Termux Jarvis, which used a timer inside its Python script).
 *
 * The AlarmManager holds the reminder even if the app is killed, so this
 * receiver is the part that actually wakes up at the right time. It
 * always posts a high-priority notification with sound — that is the
 * part that cannot fail silently. It then tries to speak the reminder
 * too, waiting up to 4 seconds for the TTS engine to become ready; if
 * the engine is not ready in time, the notification still stands on
 * its own and nothing is retried.
 */
class ReminderReceiver : BroadcastReceiver() {

    companion object {
        const val EXTRA_TEXT = "reminder_text"
        private const val CHANNEL_ID = "heygobi_reminders"
        private const val NOTIFICATION_ID = 1001
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val text = intent?.getStringExtra(EXTRA_TEXT)?.takeIf { it.isNotBlank() } ?: "Reminder"
        val appContext = context.applicationContext
        val pending = goAsync()

        // --- Notification (always) ---
        val openIntent = PendingIntent.getActivity(
            appContext, 0,
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notificationManager =
            appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply { description = "Voice reminders from The Structure" }
            )
        }
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Reminder")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        notificationManager.notify(NOTIFICATION_ID, notification)

        // --- Spoken reminder (best effort, never blocks the notification) ---
        val handler = Handler(Looper.getMainLooper())
        val tts = TtsEngine(appContext)
        val startedAt = android.os.SystemClock.elapsedRealtime()
        var spoken = false
        var finished = false
        fun finish() {
            if (finished) return
            finished = true
            try {
                tts.shutdown()
            } catch (_: Exception) {
            }
            try {
                pending.finish()
            } catch (_: Exception) {
            }
        }
        val poll = object : Runnable {
            override fun run() {
                if (finished) return
                if (tts.ready.value) {
                    spoken = true
                    tts.speak("Guruvu garu, reminder: $text")
                    // Give the utterance time to play, then shut down.
                    handler.postDelayed({ finish() }, 8_000L)
                    return
                }
                if (android.os.SystemClock.elapsedRealtime() - startedAt < 4_000L) {
                    handler.postDelayed(this, 500L)
                } else {
                    // TTS not ready in time: the notification already fired.
                    finish()
                }
            }
        }
        handler.post(poll)
        // Safety net: never hold the broadcast open past ~12 seconds.
        handler.postDelayed({ if (!spoken) finish() }, 12_000L)
    }
}
