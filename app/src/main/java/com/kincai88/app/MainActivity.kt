package com.kincai88.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var splashOverlay: FrameLayout

    private val candidateUrls = listOf(
        "https://kincai88ku.shop",
        "https://kincai88.sbs",
        "https://kincai88.web.id"
    )
    private var currentIndex = 0
    private var pageLoadedSuccessfully = false
    private val notifChannelId = "kincai88_alerts"

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            checkRemoteNotification()
            scheduleNotifWorker()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        createNotificationChannel()
        askNotificationPermissionIfNeeded()

        val rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0B0F1A"))
        }

        swipeRefresh = SwipeRefreshLayout(this).apply {
            setColorSchemeColors(Color.parseColor("#D4AF37"))
        }

        webView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#0B0F1A"))
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }

        configureWebView()
        swipeRefresh.addView(webView)
        swipeRefresh.setOnRefreshListener {
            pageLoadedSuccessfully = false
            webView.settings.cacheMode = WebSettings.LOAD_DEFAULT
            webView.reload()
            checkRemoteNotification()
        }

        splashOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0B0F1A"))
            val text = TextView(context).apply {
                text = "KINCAI88"
                setTextColor(Color.parseColor("#D4AF37"))
                textSize = 26f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
            }
            val spinner = ProgressBar(context).apply {
                isIndeterminate = true
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                ).apply { topMargin = 140 }
            }
            addView(
                text,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
            addView(spinner)
        }

        rootLayout.addView(swipeRefresh)
        rootLayout.addView(splashOverlay)
        setContentView(rootLayout)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })

        val extraUrl = intent?.getStringExtra("target_url")
        if (!extraUrl.isNullOrBlank()) {
            pageLoadedSuccessfully = false
            swipeRefresh.isRefreshing = true
            webView.loadUrl(extraUrl)
        } else {
            loadCurrentCandidate()
        }

        checkRemoteNotification()
        scheduleNotifWorker()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val extraUrl = intent.getStringExtra("target_url")
        if (!extraUrl.isNullOrBlank()) {
            pageLoadedSuccessfully = false
            swipeRefresh.isRefreshing = true
            webView.loadUrl(extraUrl)
        }
    }

    override fun onResume() {
        super.onResume()
        checkRemoteNotification()
    }

    private fun scheduleNotifWorker() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<NotifWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "kincai88_notif_worker",
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private fun configureWebView() {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            blockNetworkImage = false
            cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = "$userAgentString Kincai88App/1.0"
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress >= 45 && splashOverlay.visibility == View.VISIBLE) {
                    splashOverlay.animate().alpha(0f).setDuration(200).withEndAction {
                        splashOverlay.visibility = View.GONE
                    }.start()
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pageLoadedSuccessfully = true
                swipeRefresh.isRefreshing = false
                if (splashOverlay.visibility == View.VISIBLE) {
                    splashOverlay.visibility = View.GONE
                }
                webView.settings.cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true && !pageLoadedSuccessfully) {
                    swipeRefresh.isRefreshing = false
                    tryNextMirror()
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val target = request?.url ?: return false
                val host = target.host.orEmpty()
                val allowedHosts = setOf("kincai88ku.shop", "kincai88.sbs", "kincai88.web.id")

                if (allowedHosts.any { host == it || host.endsWith(".$it") }) {
                    return false
                }
                if (target.scheme == "http" || target.scheme == "https") {
                    startActivity(Intent(Intent.ACTION_VIEW, target))
                    return true
                }
                return false
            }
        }
    }

    private fun loadCurrentCandidate() {
        pageLoadedSuccessfully = false
        swipeRefresh.isRefreshing = true
        webView.loadUrl(candidateUrls[currentIndex])
    }

    private fun tryNextMirror() {
        if (currentIndex + 1 < candidateUrls.size) {
            currentIndex++
            loadCurrentCandidate()
        } else {
            splashOverlay.visibility = View.GONE
            val fallbackHtml = """
                <html><body style="background:#0B0F1A;color:#F8FAFC;font-family:sans-serif;padding:24px;text-align:center;">
                <h2 style="color:#D4AF37;">KINCAI88</h2>
                <p>Domain utama maupun cadangan sedang terganggu atau terblokir.</p>
                <p>Silakan tarik ke bawah untuk refresh atau cek link alternatif terbaru.</p>
                </body></html>
            """.trimIndent()
            webView.loadDataWithBaseURL(null, fallbackHtml, "text/html", "UTF-8", null)
        }
    }

    private fun checkRemoteNotification() {
        Thread {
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
                if (body.isNullOrBlank()) return@Thread

                val json = JSONObject(body)
                if (!json.optBoolean("ok", false) || json.isNull("data")) return@Thread

                val data = json.getJSONObject("data")
                val id = data.optInt("id", 0)
                val judul = data.optString("judul", "KINCAI88")
                val pesan = data.optString("pesan", "")
                val targetUrl = data.optString("target_url", candidateUrls.first())
                    .replace("\\/", "/")

                val prefs = getSharedPreferences("kincai88_prefs", MODE_PRIVATE)
                val lastId = prefs.getInt("last_notif_id", 0)
                if (id > 0 && id != lastId && pesan.isNotBlank()) {
                    prefs.edit().putInt("last_notif_id", id).apply()
                    runOnUiThread {
                        showLocalNotification(judul, pesan, targetUrl, id)
                    }
                }
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun askNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                notifChannelId,
                "Informasi KINCAI88",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Pemberitahuan dan pembaruan tautan KINCAI88"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun showLocalNotification(
        title: String,
        message: String,
        targetUrl: String = candidateUrls.first(),
        notifId: Int = 1001
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("target_url", targetUrl)
            data = Uri.parse("kincai88://notif/$notifId")
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, notifChannelId)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(notifId, notification)
    }
}
