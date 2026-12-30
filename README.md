# P65 Liquid Suite 2.1 beta — khusus itel P65

Berbasis versi 1.2 yang sebelumnya diuji pengguna. Pengembangan Android Kotlin untuk menampilkan notifikasi pengguna secara lokal, dengan desain Liquid Glass original. ID paket dan nama komponen listener tetap `com.prstn.dynamicbar` dan `.DynamicBarService` agar alur izin tetap kompatibel.

## Fitur yang diteruskan dari v2.0
- Lima opsi animasi: pop-up dari kamera, slide kiri, slide kanan, melebar dari tengah, dan fade. Posisi mengikuti cutout tengah bila diketahui; atur offset X/Y dan nonaktifkan penempatan area kamera jika firmware membatasi.
- Delapan tema Liquid Glass dan pilihan warna aksen HEX; slider kilau dan kepekatan, pratinjau menggunakan komponen overlay yang sama.
- Pemilih aplikasi notifikasi (launcher apps dan aplikasi populer). WhatsApp/Instagram default mengikuti pengaturan lama; hanya sumber yang dipilih diproses.
- Notifikasi aktif pertama plus dua ikon antrean di samping, penghitung untuk antrean lain; sentuh untuk membuka daftar. Tutup item secara lokal tanpa menghapus notifikasi sistem.
- Antrean dibatasi 20 item dalam RAM, tanpa histori penyimpanan. Popup dapat menyusut ke antrean ikon 30 detik; layar terkunci, izin dicabut, atau service putus menghapus antrean.
- Balas langsung untuk notifikasi yang menyediakan tindakan RemoteInput teks dan dikenali sebagai tindakan balas. Panel balas transparan terpisah membuka keyboard Android setelah disentuh. Pesan tidak dikirim sebelum tombol Kirim ditekan. Status sukses berarti tindakan diserahkan ke aplikasi asal, bukan jaminan pesan sudah diterima.
- Widget layar utama jam digital, tanggal, dan indikator baterai. Warna tema dan aksen ikut pengaturan. Jam/tanggal mengikuti jam perangkat; baterai diperbarui oleh launcher tiap sekitar 30 menit atau sentuh widget untuk refresh. Pin tergantung dukungan launcher.
- Dashboard berisi navigasi ke fungsi utama. PermissionState, package ID, pengaturan overlay/listener, dan workflow build dipertahankan.

## Batasan
- Android menggunakan `TYPE_APPLICATION_OVERLAY`: bar bukan bagian asli kamera/status bar. Firmware itel dapat menggeser atau menyembunyikan overlay. Animasi mensimulasikan muncul dari kamera, bukan mengubah komponen sistem.
- Kaca transparan berlapis shader/gradien bukan blur asli layar lain. Tidak ada izin internet, aksesibilitas, kamera, atau perekaman layar.
- Reply hanya muncul jika aplikasi menyediakan aksi yang kompatibel; jika peluncuran panel dibatasi OEM, gunakan tombol Buka aplikasi.
- Widget cuaca, pemutar musik, kalender agenda, dan shortcut belum termasuk beta tahap ini.
- Tidak mengunci instalasi terhadap model lain, tetapi posisi/target desain khusus itel P65.
- Pengujian perangkat dan build APK belum dilakukan pada revisi ini. Lakukan pengujian bertahap sebelum mengganti APK 1.2.

## Build / update
1. Ekstrak ZIP. Upload isi folder ke repository GitHub yang sama (pertahankan struktur app dan .github).
2. Commit ke main. Pilih Actions > Build APK; unduh P65DynamicBar-Debug setelah sukses.
3. Ekstrak artifact dan pasang app-debug.apk. Tanda tangan APK update harus sama; bila berbeda, Android dapat menolak. Instal ulang menghapus pengaturan/izin lama.
4. Gunakan tombol Tes WhatsApp, Tes Instagram, dan Tes 3 notifikasi. Ubah tema dan animasi sebelum menekan tes.
5. Jika akses notifikasi belum aktif, ikuti panduan izin sistem Android yang disediakan dashboard. Baca penjelasan keamanan dan berikan akses hanya jika mempercayai aplikasi.
6. Jika kamera tertutup atau posisi tidak pas, nonaktifkan "Sejajarkan ke area kamera" dan sesuaikan offset horizontal/vertikal.

## Checklist uji di itel P65
- Pastikan izin overlay dan listener tetap diberikan atau aktifkan kembali jika perlu.
- Uji kelima animasi di halaman utama, aplikasi terang/gelap, posisi kamera, rotasi dan ukuran font besar.
- Tes tiga demo, buka antrean, hapus item, tunggu menyusut/timeout. Tes demo tidak memiliki aksi kirim.
- Pilih WA/IG/TG (atau aplikasi terpasang lain), kirim pesan nyata dari perangkat lain. Verifikasi antrian, ikon, pembaruan dan notifikasi yang dibatalkan.
- Tekan Balas langsung pada sumber yang mendukung, tulis pesan, dan kirim; periksa penerima benar. Uji pembatalan, layar terkunci, notifikasi dihapus saat menulis, serta izin dicabut.
- Pin ketiga widget, cocokkan jam/tanggal/baterai, ganti tema dan sentuh baterai untuk refresh.
- Uji layar mati, pengaturan privasi, jeda, koneksi ulang. Tidak boleh menyimpan isi notifikasi ke disk.

## P65 Liquid Suite v2.1 Beta
Upgrade dari versi 2.0 yang sebelumnya berjalan di itel P65. Paket dan alur izin Android tetap sama.

### Liquid Clock / wallpaper layar kunci
- Buka tab **Lock Screen** > **Buka editor jam wallpaper**.
- Pilih foto latar sendiri atau latar abstrak bawaan. Enam font, empat gaya (Solid, Soft Glass, Outline, Gradient), palet warna/HEX, ukuran, posisi horizontal/vertikal, kepekatan, tanggal, 12/24 jam dan tingkat penggelapan.
- Layer kedalaman opsional: pilih PNG objek transparan yang memiliki framing sama dengan foto latar. Jam dirender di antara foto latar dan PNG tersebut. Ini bukan ekstraksi subjek otomatis.
- Pratinjau dan live wallpaper memakai renderer yang sama. Foto dipilih melalui pemilih dokumen Android dan disimpan hanya di penyimpanan privat aplikasi; ukuran gambar dibatasi untuk memory. Jam mengikuti waktu perangkat dan digambar ulang per menit ketika wallpaper terlihat.
- **Terapkan wallpaper jam** membuka pemilih live wallpaper Android. Pilih layar kunci bila itel OS menyediakan opsi tersebut. Bila hanya ada Home/Home+Lock, perangkat tidak mendukung pemilihan Lock saja melalui cara ini. Jam bawaan lock screen mungkin tetap terlihat; aplikasi biasa tidak menghapus/mengganti jam sistem atau mengubah kunci layar. Ini bukan widget lock screen native.
- Tidak menambahkan izin storage/kamera/internet atau aksesibilitas; tidak menampilkan isi notifikasi pada layar terkunci.

### Live Activity dan gestur
- Pengisian daya, status baterai, dan peringatan baterai lemah dapat muncul saat listener tersambung dan layar tidak terkunci. Toggle dapat dimatikan. Aktivitas tidak menggusur antrean notifikasi yang sedang dibuka.
- Timer 1–60 menit dan stopwatch, tampilan diperbarui per detik saat bar aktif. Timer berjalan di memori selama proses aplikasi hidup, **bukan alarm andal ketika proses dihentikan atau perangkat tidur**. Popup timer dapat ditampilkan ulang dari dashboard. Bar live menutup otomatis setelah waktu tertentu dan tidak tampil saat layar terkunci.
- Kontrol media berdasarkan MediaSession yang aktif, diakses hanya memakai izin listener yang sudah ada. Buka dari menu Live Activity; kontrol sebelumnya/berikutnya/play-pause muncul sesuai dukungan aplikasi. Tidak menambah layanan media sendiri atau memainkan musik baru.
- Gestur pada kartu utama: tap sekali membuka antrean, dua kali membuka aplikasi jika tersedia, tahan untuk memperluas, geser horizontal untuk memutar antrean, geser atas untuk menutup. Dapat dimatikan. Haptic mengikuti pengaturan sistem.
- Durasi animasi masuk dapat diatur 180–650 ms.
- Panduan Spanduk OFF khusus itel P65 agar popup bawaan tidak muncul tanpa menonaktifkan izin notifikasi.
- Widget cuaca, analog, shortcut launcher, monitor perangkat dan Bluetooth terpisah masih direncanakan; tiga widget dari v2.0 tetap ada. Efek kaca tetap simulasi transparansi/gradien.

### Uji v2.1
1. Pastikan Build APK di GitHub Actions berhasil. APK update memerlukan signing key yang sama. Jangan hapus versi lama sebelum memastikan APK baru berhasil build.
2. Cek alur izin dan pesan WhatsApp asli. Tes antrean, reply, swipe/tap, animasi cepat/lambat dan mode privasi seperti v2.0.
3. Buka Liquid Clock. Cek preview enam font, warna custom, ukuran/posisi, tanggal, foto JPG dan PNG transparan. Pilih live wallpaper dan verifikasi apakah itel OS menampilkan opsi lock screen. Tes jam setelah satu menit, rotasi, kunci/buka layar dan penggantian wallpaper.
4. Uji charger tersambung/terlepas saat layar menyala, timer singkat, stopwatch mulai/jeda/reset, media aktif dengan/ tanpa aksi. Cek popup tidak mengganggu antrean notifikasi.
5. Periksa widget v2.0 setelah ganti tema.
6. Posisi dan dukungan wallpaper layar kunci bergantung firmware; efek jam di belakang objek memerlukan gambar foreground transparan yang sesuai.

Status: pemeriksaan statis resource/struktur project dilakukan; belum dibuild APK atau diuji langsung di perangkat pada revisi ini.
