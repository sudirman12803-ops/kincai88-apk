package com.kincai88.app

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
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class NotifWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val endpoints = listOf(
                "https://kincai88ku.shop/api/notif.php",
                "https://kincai88.sbs/api/notif.php",
                "https://kincai88.web.id/api/notif.php"
            )

            var body: String? = null
            for (ep in endpoints) {
                try {
                    val conn = (URL(ep).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 6000
                        readTimeout = 6000
                        requestMethod = "GET"
                        setRequestProperty("Cache-Control", "no-cache")
                    }
                    if (conn.responseCode == 200) {
                        body = conn.inputStream.bufferedReader().use { it.readText() }
                        conn.disconnect()
                        break
                    }
                    conn.disconnect()
                } catch (_: Exception) {
                }
            }

            if (body.isNullOrBlank()) return@withContext Result.retry()

            val json = JSONObject(body)
            if (!json.optBoolean("ok", false) || json.isNull("data")) {
                return@withContext Result.success()
            }

            val data = json.getJSONObject("data")
            val id = data.optInt("id", 0)
            val judul = data.optString("judul", "KINCAI88")
            val pesan = data.optString("pesan", "")
            val targetUrl = data.optString("target_url", "https://kincai88ku.shop")
                .replace("\\/", "/")

            val prefs = applicationContext.getSharedPreferences("kincai88_prefs", Context.MODE_PRIVATE)
            val lastId = prefs.getInt("last_notif_id", 0)

            if (id > 0 && id != lastId && pesan.isNotBlank()) {
                prefs.edit().putInt("last_notif_id", id).apply()
                showNotification(id, judul, pesan, targetUrl)
            }

            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun showNotification(id: Int, title: String, message: String, targetUrl: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val channelId = "kincai88_alerts"
        val manager = applicationContext.getSystemService(NotificationManager::class.java)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Informasi KINCAI88",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Pemberitahuan dan pembaruan tautan KINCAI88"
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("target_url", targetUrl)
            data = Uri.parse("kincai88://notif/$id")
        }

        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            id,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        manager.notify(id, notification)
    }
}
