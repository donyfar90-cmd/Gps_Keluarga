package com.keluarga.gps

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var btnJoin: Button
    private lateinit var btnStart: Button
    private lateinit var btnLeave: Button
    private val prefs by lazy { getSharedPreferences("cfg", MODE_PRIVATE) }
    private val joined get() = prefs.getString("token", null) != null

    private fun has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private val scan = registerForActivityResult(ScanContract()) { r -> r.contents?.let { join(it) } }
    private val askBasic = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { askBackground() }
    private val askBg = registerForActivityResult(ActivityResultContracts.RequestPermission()) { startTracking() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(48, 48, 48, 48)
        }
        status = TextView(this).apply { textSize = 16f; gravity = Gravity.CENTER; setPadding(0, 0, 0, 48) }
        btnJoin = Button(this).apply {
            text = "Gabung Keluarga (scan QR)"
            setOnClickListener {
                scan.launch(ScanOptions().setPrompt("Scan QR dari admin").setBeepEnabled(false).setOrientationLocked(false))
            }
        }
        btnStart = Button(this).apply { text = "Aktifkan / periksa izin"; setOnClickListener { beginSetup() } }
        btnLeave = Button(this).apply { text = "Keluar dari keluarga"; setOnClickListener { leave() } }
        listOf(status, btnJoin, btnStart, btnLeave).forEach { root.addView(it) }
        setContentView(root)
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        btnJoin.visibility = if (joined) android.view.View.GONE else android.view.View.VISIBLE
        btnStart.visibility = if (joined) android.view.View.VISIBLE else android.view.View.GONE
        btnLeave.visibility = btnStart.visibility
        val bgOk = Build.VERSION.SDK_INT < 29 || has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        status.text = when {
            !joined -> "Belum bergabung. Scan QR dari admin."
            has(Manifest.permission.ACCESS_FINE_LOCATION) && bgOk -> "Aktif: lokasi dibagikan ke keluarga.\nAnda tidak perlu membuka aplikasi ini lagi."
            else -> "Izin belum lengkap. Tekan \"Aktifkan / periksa izin\" lalu pilih \"Selalu izinkan\"."
        }
    }

    private fun join(raw: String) = thread {
        try {
            val j = JSONObject(raw)
            val s = j.getString("s").trimEnd('/'); val t = j.getString("t")
            val c = URL("$s/api/me").openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 10000
            c.setRequestProperty("Authorization", "Bearer $t")
            if (c.responseCode != 200) throw Exception("kode tidak valid")
            prefs.edit().putString("server", s).putString("token", t).apply()
            runOnUiThread { refresh(); beginSetup() }
        } catch (e: Exception) {
            runOnUiThread { status.text = "Gagal gabung: ${e.message}" }
        }
    }

    // Langkah 1: penjelasan, lalu izin lokasi + notifikasi
    private fun beginSetup() {
        AlertDialog.Builder(this).setTitle("Izin lokasi")
            .setMessage("Agar keluarga bisa melihat posisi Anda, aplikasi perlu akses lokasi \"Selalu izinkan\". " +
                "Notifikasi tetap akan tampil selama lokasi dibagikan.")
            .setPositiveButton("Aktifkan") { _, _ ->
                val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
                askBasic.launch(perms.toTypedArray())
            }.show()
    }

    // Langkah 2: "Selalu izinkan" (Android 10+ harus diminta terpisah)
    private fun askBackground() {
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) { refresh(); return }
        if (Build.VERSION.SDK_INT >= 29 && !has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            AlertDialog.Builder(this).setTitle("Satu langkah lagi")
                .setMessage("Di halaman berikutnya pilih \"Selalu izinkan\" agar lokasi tetap terkirim saat aplikasi ditutup.")
                .setPositiveButton("Lanjut") { _, _ -> askBg.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }.show()
        } else startTracking()
    }

    private fun startTracking() {
        if (has(Manifest.permission.ACCESS_FINE_LOCATION))
            ContextCompat.startForegroundService(this, Intent(this, LocationService::class.java))
        refresh()
    }

    private fun leave() {
        stopService(Intent(this, LocationService::class.java))
        prefs.edit().clear().apply(); refresh()
    }
}
