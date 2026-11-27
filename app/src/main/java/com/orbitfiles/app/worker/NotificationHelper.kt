package com.orbitfiles.app.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.orbitfiles.app.MainActivity
import com.orbitfiles.app.R
import com.orbitfiles.app.domain.engine.FormatUtils
import com.orbitfiles.app.domain.model.MessAnalysisResult
import com.orbitfiles.app.domain.model.SourceFolderConfig

object NotificationHelper {

    const val CHANNEL_ID_MESS = "mess_alerts"

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID_MESS,
            context.getString(R.string.notification_channel_mess_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notification_channel_mess_desc)
        }
        manager.createNotificationChannel(channel)
    }

    fun postMessNotification(
        context: Context,
        source: SourceFolderConfig,
        result: MessAnalysisResult
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannels(context)

        val deepLinkIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("orbitfiles://router/${source.id}")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            source.id.toInt(),
            deepLinkIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val formattedSize = FormatUtils.formatBytes(result.totalBytes)
        val title = "${source.displayName} needs organizing"
        val body = "${source.displayName} has ${result.totalUnorganizedFiles} messy files across ${result.distinctCategoryCount} types ($formattedSize)"

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_MESS)
            .setSmallIcon(R.drawable.ic_notification_orbit)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .addAction(
                R.drawable.ic_notification_orbit,
                "Review & Organize",
                pendingIntent
            )
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(
            10_000 + source.id.toInt(),
            notification
        )
    }
}
