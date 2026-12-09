package com.luiz.localizadorfamilia

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Serviço em primeiro plano que acompanha o GPS e envia cada posição
 * para a MainActivity (que repassa à página Web, que grava no Firestore).
 * A notificação persistente é exigência do Android para serviços de
 * localização em 2º plano — e deixa claro que o app está compartilhando.
 */
class LocationService : Service(), LocationListener {

    companion object {
        private const val CHANNEL_ID = "localizador_familia_sharing"
        private const val NOTIFICATION_ID = 1
        private const val MIN_TIME_MS = 15_000L
        private const val MIN_DISTANCE_M = 10f
    }

    private var locationManager: LocationManager? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        startLocationUpdates()
        return START_STICKY
    }

    override fun onDestroy() {
        stopLocationUpdates()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.sharing_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.sharing_channel_desc)
            }
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.sharing_notification_title))
            .setContentText(getString(R.string.sharing_notification_text))
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }

    private fun startLocationUpdates() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf()
            return
        }
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        try {
            if (locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true) {
                locationManager?.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, MIN_TIME_MS, MIN_DISTANCE_M, this
                )
            }
            if (locationManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true) {
                locationManager?.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER, MIN_TIME_MS, MIN_DISTANCE_M, this
                )
            }
            // Envia a última posição conhecida imediatamente, sem esperar o GPS.
            val last = locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            last?.let { onLocationChanged(it) }
        } catch (_: SecurityException) {
            stopSelf()
        }
    }

    private fun stopLocationUpdates() {
        try { locationManager?.removeUpdates(this) } catch (_: Exception) { }
        locationManager = null
    }

    override fun onLocationChanged(location: Location) {
        // Guarda a última posição para a página ler ao abrir.
        getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putFloat(MainActivity.PREF_LAST_LAT, location.latitude.toFloat())
            .putFloat(MainActivity.PREF_LAST_LNG, location.longitude.toFloat())
            .putFloat(MainActivity.PREF_LAST_ACC, location.accuracy)
            .putLong(MainActivity.PREF_LAST_TIME, location.time)
            .apply()

        // Avisa a Activity, que repassa à página Web.
        sendBroadcast(
            Intent(MainActivity.ACTION_LOCATION_UPDATE).apply {
                putExtra(MainActivity.EXTRA_LAT, location.latitude)
                putExtra(MainActivity.EXTRA_LNG, location.longitude)
                putExtra(MainActivity.EXTRA_ACC, location.accuracy)
                putExtra(MainActivity.EXTRA_TIME, location.time)
            }
        )
    }

    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
}
