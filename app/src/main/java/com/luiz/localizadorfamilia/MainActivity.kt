package com.luiz.localizadorfamilia

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var pendingGeoCallback: GeolocationPermissions.Callback? = null
    private var pendingGeoOrigin: String? = null

    companion object {
        const val ACTION_LOCATION_UPDATE = "com.luiz.localizadorfamilia.LOCATION_UPDATE"
        const val EXTRA_LAT = "lat"
        const val EXTRA_LNG = "lng"
        const val EXTRA_ACC = "acc"
        const val EXTRA_TIME = "time"
        const val PREFS_NAME = "localizador_familia"
        const val PREF_LAST_LAT = "last_lat"
        const val PREF_LAST_LNG = "last_lng"
        const val PREF_LAST_ACC = "last_acc"
        const val PREF_LAST_TIME = "last_time"
        const val PREF_SHARING = "sharing"

        private const val REQ_FOREGROUND_LOCATION = 1001
        private const val REQ_NOTIFICATION = 1002
        private const val REQ_BACKGROUND_LOCATION = 1003
    }

    private val locationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_LOCATION_UPDATE) return
            val lat = intent.getDoubleExtra(EXTRA_LAT, 0.0)
            val lng = intent.getDoubleExtra(EXTRA_LNG, 0.0)
            val acc = intent.getFloatExtra(EXTRA_ACC, 0f)
            val time = intent.getLongExtra(EXTRA_TIME, 0L)
            if (::webView.isInitialized) {
                webView.evaluateJavascript(
                    "window.__nativeLocation && window.__nativeLocation($lat, $lng, $acc, $time)",
                    null
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webview)
        val settings: WebSettings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true // localStorage: círculo, nome e preferências
        settings.databaseEnabled = true
        settings.setGeolocationEnabled(true)
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.cacheMode = WebSettings.LOAD_DEFAULT

        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")

        webView.webChromeClient = object : WebChromeClient() {
            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback
            ) {
                if (ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    callback.invoke(origin, true, false)
                } else {
                    // Guarda o pedido e pergunta a permissão ao usuário primeiro.
                    pendingGeoCallback = callback
                    pendingGeoOrigin = origin
                    requestForegroundLocation()
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                return handleExternalUrl(request.url.toString())
            }

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                return handleExternalUrl(url)
            }
        }

        if (savedInstanceState == null) {
            webView.loadUrl("file:///android_asset/index.html")
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })

        // Se o compartilhamento estava ligado quando o app fechou, retoma o serviço.
        if (isSharingEnabled()) {
            ensurePermissionsAndStartService()
        }
    }

    override fun onResume() {
        super.onResume()
        ContextCompat.registerReceiver(
            this, locationReceiver,
            IntentFilter(ACTION_LOCATION_UPDATE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(locationReceiver) } catch (_: Exception) { }
    }

    /** Ponte JS -> nativo: bateria, controle do serviço e última posição conhecida. */
    inner class AndroidBridge {
        @JavascriptInterface
        fun getBatteryLevel(): Int {
            val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
            return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        }

        @JavascriptInterface
        fun isSharing(): Boolean = isSharingEnabled()

        @JavascriptInterface
        fun startSharing() {
            runOnUiThread { ensurePermissionsAndStartService() }
        }

        @JavascriptInterface
        fun stopSharing() {
            runOnUiThread {
                setSharingEnabled(false)
                stopService(Intent(this@MainActivity, LocationService::class.java))
            }
        }

        @JavascriptInterface
        fun getLastLocation(): String {
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            val lat = prefs.getFloat(PREF_LAST_LAT, 0f)
            val lng = prefs.getFloat(PREF_LAST_LNG, 0f)
            val acc = prefs.getFloat(PREF_LAST_ACC, 0f)
            val time = prefs.getLong(PREF_LAST_TIME, 0L)
            return "{\"lat\":$lat,\"lng\":$lng,\"acc\":$acc,\"time\":$time}"
        }
    }

    private fun isSharingEnabled(): Boolean =
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(PREF_SHARING, false)

    private fun setSharingEnabled(value: Boolean) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putBoolean(PREF_SHARING, value).apply()
    }

    // ---------- Permissões ----------

    fun hasForegroundLocation(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun hasBackgroundLocation(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        } else true

    fun hasNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true

    /** Fluxo em etapas: localização -> notificação -> localização em 2º plano. */
    fun ensurePermissionsAndStartService() {
        if (!hasForegroundLocation()) {
            requestForegroundLocation()
            return
        }
        if (!hasNotificationPermission()) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATION
            )
            return
        }
        if (!hasBackgroundLocation()) {
            AlertDialog.Builder(this)
                .setTitle("Localização em 2º plano")
                .setMessage(
                    "Para que a família veja você mesmo com o app fechado, " +
                    "permita a localização o tempo todo. Na próxima tela, escolha " +
                    "\"Permitir o tempo todo\" (ou \"Permitir sempre\")."
                )
                .setPositiveButton("Continuar") { _, _ ->
                    ActivityCompat.requestPermissions(
                        this,
                        arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                        REQ_BACKGROUND_LOCATION
                    )
                }
                .setNegativeButton("Só com o app aberto") { _, _ -> startLocationService() }
                .show()
            return
        }
        startLocationService()
    }

    private fun requestForegroundLocation() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ),
            REQ_FOREGROUND_LOCATION
        )
    }

    private fun startLocationService() {
        setSharingEnabled(true)
        val intent = Intent(this, LocationService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        Toast.makeText(this, "Compartilhando localização com a família", Toast.LENGTH_SHORT).show()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            REQ_FOREGROUND_LOCATION -> {
                val granted = grantResults.isNotEmpty() &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED
                val origin = pendingGeoOrigin
                val callback = pendingGeoCallback
                pendingGeoOrigin = null
                pendingGeoCallback = null
                if (origin != null && callback != null) {
                    callback.invoke(origin, granted, false)
                }
                if (granted && isSharingEnabled()) ensurePermissionsAndStartService()
            }
            REQ_NOTIFICATION, REQ_BACKGROUND_LOCATION -> {
                if (isSharingEnabled()) ensurePermissionsAndStartService()
            }
        }
    }

    /**
     * Links externos (Google Maps / Waze / SMS / telefone) abrem no app
     * correspondente, não dentro do WebView. Todo o resto carrega na página.
     */
    private fun handleExternalUrl(url: String): Boolean {
        val uri = Uri.parse(url)
        val host = uri.host ?: ""
        val scheme = uri.scheme ?: ""
        val path = uri.path ?: ""
        val isExternal =
            (host.contains("google.com") && path.startsWith("/maps")) ||
                host == "maps.google.com" ||
                host == "maps.app.goo.gl" ||
                host.contains("waze.com") ||
                scheme == "geo" ||
                scheme == "google.navigation" ||
                scheme == "waze" ||
                scheme == "sms" ||
                scheme == "smsto" ||
                scheme == "tel"
        if (isExternal) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (e: Exception) {
                // Nenhum app correspondente: abre no navegador.
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: Exception) { }
            }
            return true
        }
        return false
    }
}
