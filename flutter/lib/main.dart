import 'dart:async';
import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:geolocator/geolocator.dart';
import 'package:http/http.dart' as http;
import 'package:mobile_scanner/mobile_scanner.dart';
import 'package:permission_handler/permission_handler.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() => runApp(const MaterialApp(home: Home()));

class Home extends StatefulWidget { const Home({super.key}); @override State<Home> createState() => _S(); }

class _S extends State<Home> {
  String? server, token;
  StreamSubscription<Position>? sub;
  String status = 'Belum aktif';

  @override void initState() { super.initState(); _load(); }

  Future<void> _load() async {
    final p = await SharedPreferences.getInstance();
    server = p.getString('s'); token = p.getString('t');
    setState(() {});
    if (server != null) _start();
  }

  Future<void> _join(String raw) async {
    try {
      final j = jsonDecode(raw);
      final r = await http.get(Uri.parse('${j['s']}/api/me'), headers: {'Authorization': 'Bearer ${j['t']}'});
      if (r.statusCode != 200) throw 'Kode tidak valid';
      final p = await SharedPreferences.getInstance();
      await p.setString('s', j['s']); await p.setString('t', j['t']);
      await _load();
    } catch (e) { setState(() => status = 'Gagal gabung: $e'); }
  }

  // Panduan izin: 1) saat digunakan, 2) "Selalu izinkan", 3) notifikasi
  Future<bool> _perms() async {
    final ok = await showDialog<bool>(context: context, builder: (c) => AlertDialog(
      title: const Text('Izin lokasi'),
      content: const Text('Agar keluarga bisa melihat posisi Anda, aplikasi perlu akses lokasi '
          '"Selalu izinkan" dan akan menampilkan notifikasi tetap selama lokasi dibagikan.'),
      actions: [TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('Aktifkan'))])) ?? false;
    if (!ok) return false;
    await Permission.notification.request();
    if (!(await Permission.locationWhenInUse.request()).isGranted) return false;
    if (!(await Permission.locationAlways.request()).isGranted) { await openAppSettings(); return false; }
    return true;
  }

  Future<void> _start() async {
    if (!await _perms()) { setState(() => status = 'Izin belum lengkap. Pilih "Selalu izinkan" di pengaturan.'); return; }
    sub?.cancel();
    sub = Geolocator.getPositionStream(locationSettings: AndroidSettings(
      accuracy: LocationAccuracy.high, distanceFilter: 20,
      intervalDuration: const Duration(seconds: 30),
      foregroundNotificationConfig: const ForegroundNotificationConfig(
        notificationTitle: 'GPS Keluarga aktif',
        notificationText: 'Lokasi Anda dibagikan ke keluarga',
        enableWakeLock: true),
    )).listen((pos) async {
      try {
        await http.post(Uri.parse('$server/api/location'),
          headers: {'Authorization': 'Bearer $token', 'Content-Type': 'application/json'},
          body: jsonEncode({'lat': pos.latitude, 'lng': pos.longitude, 'acc': pos.accuracy,
                            'ts': DateTime.now().millisecondsSinceEpoch}));
        setState(() => status = 'Terkirim ${TimeOfDay.now().format(context)}');
      } catch (_) { setState(() => status = 'Gagal kirim, mencoba lagi...'); }
    });
    setState(() => status = 'Aktif');
  }

  Future<void> _leave() async {
    await sub?.cancel();
    (await SharedPreferences.getInstance()).clear();
    server = token = null; setState(() => status = 'Belum aktif');
  }

  @override Widget build(BuildContext c) => Scaffold(
    appBar: AppBar(title: const Text('GPS Keluarga')),
    body: Padding(padding: const EdgeInsets.all(20), child: server == null
      ? Column(children: [
          const Text('Scan QR dari admin untuk bergabung', style: TextStyle(fontSize: 16)),
          const SizedBox(height: 12),
          Expanded(child: MobileScanner(onDetect: (cap) {
            final v = cap.barcodes.firstOrNull?.rawValue;
            if (v != null && server == null) _join(v);
          })),
          Text(status),
        ])
      : Column(mainAxisAlignment: MainAxisAlignment.center, children: [
          const Icon(Icons.location_on, size: 64),
          Text(status, textAlign: TextAlign.center),
          const SizedBox(height: 20),
          ElevatedButton(onPressed: _start, child: const Text('Aktifkan ulang')),
          TextButton(onPressed: _leave, child: const Text('Keluar dari keluarga')),
        ])));
}
