package com.keluarga.gps

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class LocationService : Service() {
    private lateinit var client: FusedLocationProviderClient
    private val io = Executors.newSingleThreadExecutor()
    private val cb = object : LocationCallback() {
        override fun onLocationResult(r: LocationResult) { r.locations.forEach { send(it) } }
    }

    override fun onCreate() {
        super.onCreate()
        client = LocationServices.getFusedLocationProviderClient(this)
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("loc", "Berbagi lokasi", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "loc")
            .setContentTitle("GPS Keluarga aktif")
            .setContentText("Lokasi Anda dibagikan ke keluarga")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(open).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(1, n)
        try {
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 30_000L)
                .setMinUpdateDistanceMeters(20f).build()
            client.requestLocationUpdates(req, cb, mainLooper)
        } catch (e: SecurityException) { stopSelf() }
        return START_STICKY
    }

    private fun send(l: Location) = io.execute {
        val p = getSharedPreferences("cfg", MODE_PRIVATE)
        val server = p.getString("server", null) ?: return@execute
        val token = p.getString("token", null) ?: return@execute
        try {
            val c = URL("$server/api/location").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true
            c.connectTimeout = 10000; c.readTimeout = 10000
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("lat", l.latitude).put("lng", l.longitude)
                .put("acc", l.accuracy.toDouble()).put("ts", l.time)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            c.responseCode; c.disconnect()
        } catch (_: Exception) { /* coba lagi pada pembaruan berikutnya */ }
    }

    override fun onDestroy() { client.removeLocationUpdates(cb); io.shutdown(); super.onDestroy() }
    override fun onBind(i: Intent?): IBinder? = null
}

// Jalankan ulang layanan setelah HP restart
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (c.getSharedPreferences("cfg", Context.MODE_PRIVATE).getString("token", null) == null) return
        try { ContextCompat.startForegroundService(c, Intent(c, LocationService::class.java)) } catch (_: Exception) {}
    }
}
