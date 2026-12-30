# P65 Dynamic Bar v1.1 — revisi

Aplikasi Android Kotlin untuk pop-up WhatsApp (termasuk Business) dan Instagram pada layar, berdasarkan source asli `jembutcoding/p65-dynamic-bar` (commit `27fa90c`). Package ID asli tetap `com.prstn.dynamicbar`.

## Perubahan
- Dashboard gelap dengan pratinjau, status dua izin dan status koneksi NotificationListenerService yang terpisah.
- Buka pengaturan overlay sesuai versi Android; halaman khusus notification listener (API 30+) dengan fallback.
- Permintaan rebind saat kembali ke aplikasi apabila akses sudah diberikan tetapi listener belum terhubung.
- Diagnostik error WindowManager, tes overlay tanpa mengandalkan listener, tombol rebind, pengaturan baterai sebagai panduan opsional.
- Overlay dengan lebar dibatasi layar, ikon notifikasi (bila tersedia), animasi singkat, teks yang tidak melampaui kartu, penutup.
- Atur posisi, durasi, sumber notifikasi, jeda, dan sembunyikan isi pesan. Tidak menambah izin internet, aksesibilitas atau telepon.
- Notifikasi bersifat lokal; teks/pengirim tidak disimpan ke disk dan overlay ditutup saat layar terkunci/mati.

## Build
1. Buka folder ini dengan Android Studio, gunakan JDK 17, Android SDK Platform 34 dan Gradle 8.7 (sesuai AGP 8.5.2).
2. Sync Gradle, lalu Build > Build APK(s). Alternatif: `gradle assembleDebug`.
3. APK akan ada di `app/build/outputs/apk/debug/app-debug.apk`. Workflow GitHub Actions yang sudah ada bisa membangun APK otomatis bila file revisi dimasukkan ke repository yang Anda kelola.
4. Jika memasang di atas versi lama, APK harus memakai signing key yang sama. Jika Android menolak karena tanda tangan berbeda, instal ulang hanya setelah mempertimbangkan bahwa pengaturan aplikasi lama terhapus.

## Izin pada HP
1. Buka P65 Dynamic Bar dan pilih **Buka pengaturan overlay**. Pada Android 11+, pilih aplikasi dari daftar. Aktifkan tampil di atas aplikasi.
2. Pilih **Buka akses notifikasi**, pilih P65 Dynamic Bar bila diperlukan, baca penjelasan izin dari Android dan konfirmasi bila Anda mempercayai aplikasi.
3. Jika Android 13+ menampilkan pesan pembatasan karena metode instalasi APK, buka **Info aplikasi** untuk membaca opsi resmi sistem. Aplikasi tidak dapat memberi izin ini secara otomatis.
4. Kembali ke dashboard. Pastikan overlay diizinkan dan listener terhubung; jika belum terhubung, pilih **Sambungkan ulang layanan**.
5. Tekan Tes WhatsApp/Instagram. Jika tes sukses tetapi notifikasi asli tidak muncul, pastikan aplikasi sumber benar-benar mengirim notifikasi sistem, tidak dinonaktifkan, dan sumbernya aktif di Personalisasi.
6. Jika layanan terputus setelah layar mati, periksa pengaturan baterai/latar belakang perangkat. Nama menu bergantung vendor.

Overlay sistem biasa tidak dapat mengambil alih status bar, menembus semua aplikasi, atau muncul di halaman yang sengaja menyembunyikan overlay.

## Checklist uji perangkat
- Instal bersih Android 8–14; cek dashboard sebelum/sesudah kedua izin disetujui.
- Tes overlay saat izin belum diberikan: harus muncul pesan.
- Beri overlay saja, tes popup: periksa layout, posisi, durasi, tombol tutup.
- Beri akses notifikasi, kembali ke dashboard: periksa status terhubung.
- Kirim pesan WhatsApp/Business/Instagram nyata; uji filter masing-masing aplikasi dan teks panjang.
- Matikan toggle Dynamic Bar atau sumber notifikasi; tidak boleh muncul notifikasi terkait.
- Uji opsi sembunyikan isi, layar terkunci, layar mati, cabut izin dan buka layar yang membatasi overlay.
- Tes rotasi, ukuran teks besar, layar dengan kamera depan, serta koneksi listener setelah restart.
- Cek instalasi APK/update pada itel P65 asli.

Status revisi: perubahan source dan struktur XML diperiksa; APK dan pengujian perangkat memerlukan toolchain Android/perangkat. Nama opsi dalam pengaturan OEM dapat berbeda.
