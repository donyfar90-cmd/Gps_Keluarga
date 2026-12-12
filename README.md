# GPS Keluarga

## Server (panel admin)
    cd server && npm init -y && npm i express
    ADMIN_PASSWORD=rahasia PUBLIC_URL=https://domain-anda.com node server.js
Buka http://server:3000 → login → "+ Undang anggota" → tampilkan QR. Pakai HTTPS (Caddy/Nginx) di produksi.

## Klien (Flutter, Android)
    flutter create gps_keluarga && salin lib/main.dart
    flutter pub add geolocator http mobile_scanner permission_handler shared_preferences
Tambahkan di android/app/src/main/AndroidManifest.xml (di dalam <manifest>):
    <uses-permission android:name="android.permission.INTERNET"/>
    <uses-permission android:name="android.permission.CAMERA"/>
    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION"/>
    <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION"/>
    <uses-permission android:name="android.permission.ACCESS_BACKGROUND_LOCATION"/>
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_LOCATION"/>
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
Jika server pakai http (bukan https), tambah android:usesCleartextTraffic="true" di <application>.
Set minSdkVersion 23 di android/app/build.gradle.
