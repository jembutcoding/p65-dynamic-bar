# P65 Liquid Suite 3.0 Alpha 2
**Revisi pengujian untuk itel P65, bukan rilis final.** Package ID tetap `com.prstn.dynamicbar`. Source Kotlin native Android, min SDK 26, target 34.

## Isi revisi
- **Eco (default aktif):** material Lite, tanpa spring, interval penjaga overlay lebih jarang, dashboard hanya membangun tab aktif. Mode hemat baterai sistem ikut memicu Eco. Matikan Eco untuk memilih Balanced/Ultra, spring dan avatar opsional.
- **Dynamic Bar:** Size Editor dengan persentase lebar, tinggi minimum dp, radius, ikon dan ukuran teks; posisi X/Y dan lima animasi dari versi sebelumnya; preview material. Tombol Buka pesan (aksi notifikasi asli) dan Buka aplikasi (launcher) dipisahkan. Pembatasan firmware Android masih mungkin mencegah peluncuran.
- **Notifikasi:** antrean maksimal 20, filter aplikasi, prioritas aplikasi, dua tap dan tahan dapat dipilih, avatar jika notifikasi menyediakan ikon besar, riwayat opsional maksimal 20 item hanya RAM. Reply hanya untuk aksi RemoteInput yang kompatibel. Tidak ada pengiriman isi notifikasi ke internet.
- **Live Activity:** baterai/charging, kontrol media, timer/stopwatch dalam proses aplikasi. Cover album jika tersedia dan Eco mati. Tambahan snapshot suhu baterai dan RAM sistem, volume media dan ketersediaan output Bluetooth, laju jaringan total perangkat diukur sementara ketika diminta (bukan monitoring kontinu).
- **Game Mode manual:** jeda overlay dari tab Lainnya; tidak melakukan deteksi otomatis game.
- **Smart Depth:** pilih JPG/PNG atau gambar yang didukung pemilih Android; pemisahan subjek otomatis satu kali menggunakan ML Kit Subject Segmentation. Model disediakan Google Play services, unduhan awal mungkin diperlukan. Foto diproses di perangkat; aplikasi menyimpan layer transparan internal dan menggunakan cache tersebut untuk preview/live wallpaper. Input diperkecil, model ditutup setelah selesai. Bila gagal, coba lagi atau gunakan layer manual. Atur posisi jam di editor. Efek tidak selalu cocok untuk setiap foto.
- **Backup/Restore:** file JSON berisi pengaturan pilihan (tema, ukuran, aplikasi, gestur, jam, dan lain-lain). Tidak mengekspor foto, isi pesan, data signing, atau izin Android.
- **Auto Updater:** pengecekan pada saat aplikasi dibuka maksimal 2x sehari, pilihan Beta/Stable, tombol unduh/pasang dengan persetujuan Android. Memverifikasi ukuran, SHA-256, versi, package dan tanda tangan yang sama dengan APK terpasang. Publikasi otomatis melalui GitHub Releases hanya jika signing permanen dikonfigurasi.

## Build tanpa membuat repository baru
1. Ekstrak ZIP. Gunakan repository yang sama, disarankan branch `develop-v3` agar versi lama main tetap aman. Upload isi ZIP (folder app, file Gradle, README). JANGAN mengunggah ZIP sebagai satu file.
2. Pastikan file `.github/workflows/build.yml` di branch yang dipilih benar-benar diganti sesuai ZIP. Jika folder dot tersembunyi, buka workflow lama di GitHub, klik Edit, dan salin isi workflow dari ZIP. File ini penting untuk versi dan updater.
3. Commit, buka Actions > Build APK > run terbaru branch yang benar. Jika belum muncul, pilih Run workflow dan branch tersebut (workflow manual tersedia jika workflow sudah ada pada default branch).
4. Tanpa signing permanen: unduh artifact `P65DynamicBar-Debug`, ekstrak APK, coba di perangkat. Jika signing berbeda, Android tidak akan memasang sebagai update.
5. Build belum dijalankan di workspace pembuat revisi karena Android SDK/Gradle tidak tersedia. Periksa log GitHub Actions bila gagal; baru tes di perangkat setelah build sukses.

## Aktifkan Auto Updater permanen (satu kali)
Aplikasi debug dari CI biasanya tidak mempunyai signing key yang konsisten antar runner. Gunakan key tetap yang hanya kamu kuasai. Jangan kirim key/password ke siapa pun atau commit ke repository publik. Buat backup offline key dan password. Bila sudah punya signing key rilis resmi sebelumnya, pakai key yang sama.

Contoh menghasilkan key baru di komputer (JDK/Java keytool harus terpasang):
```sh
keytool -genkeypair -v -keystore p65-release.jks -storetype JKS -alias p65release -keyalg RSA -keysize 2048 -validity 10000
```
Simpan file ini di luar folder repository. Untuk memperoleh nilai Base64 di PowerShell (dijalankan dari direktori yang memuat file):
```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path ".\p65-release.jks").Path)) | Set-Clipboard
```
Di repo GitHub: Settings > Secrets and variables > Actions > New repository secret. Buat empat secret:
- `P65_KEYSTORE_BASE64` = hasil Base64
- `P65_KEYSTORE_PASSWORD` = password keystore
- `P65_KEY_ALIAS` = alias (mis. p65release)
- `P65_KEY_PASSWORD` = password key

Kosongkan clipboard setelah memasukkan secret. Jangan pernah mengunggah file keystore, Base64, atau password sebagai file sumber. Pastikan GitHub Actions boleh menulis release sesuai konfigurasi repo.

Setelah empat secret ada, jalankan workflow. Selain debug artifact, jika berhasil muncul artifact `P65DynamicBar-Signed` dan GitHub Releases berisi `p65-update.apk` dan `p65-update.json`. Push ke main/develop-v3 mempublikasikan beta; Stable hanya setelah QA melalui Run workflow pada main dengan opsi publish_stable.

Pasang **APK signed** pertama dari sumber resmi repo. Jika signing key APK lama berbeda, migrasi satu kali membutuhkan uninstall lama sebelum memasang APK signed; **jangan uninstall sebelum mendapatkan APK signed yang sudah berhasil dibangun, dan simpan pengaturan/backup serta APK lama terlebih dahulu**. Izin notification access dan overlay perlu digrant kembali jika aplikasi dihapus. Berikutnya, setiap update yang signed dengan key yang sama dan versionCode lebih tinggi dapat diinstal di atas versi lama tanpa uninstall. Buka tab Lainnya > Pusat pembaruan. Android tetap meminta konfirmasi install; update tidak berjalan diam-diam. Jika publish release gagal tetapi signed artifact sudah tersedia, periksa log dan izin/target GitHub sebelum mencoba ulang.

Pengguna mungkin harus mengizinkan aplikasi memasang APK dari sumber ini. Updater mengakses repository publik tetap `jembutcoding/p65-dynamic-bar`; bila repo dipindah, konfigurasi diperlukan. Tidak mengirim wallpaper, notifikasi, key, atau identifier perangkat. Check otomatis hanya ketika app dibuka (bukan layanan background). 

## Catatan lock screen
- Clock Wallpaper adalah live wallpaper, bukan pengganti lock screen Android. Jam bawaan itel tidak dapat dihapus melalui aplikasi ini. Pemilihan lock-only bergantung dukungan firmware. Tidak meminta PIN atau meniru mekanisme kunci sistem.
- Smart Depth eksperimental. Pertama kali, Google Play services mungkin mengunduh model; pilih backdrop dengan subjek jelas. Jika gagal, tap ulang generate atau pakai wallpaper biasa.
- Layer foto manual opsional masih tersedia. Tidak perlu menyiapkan PNG transparan untuk alur otomatis.
- Bar tidak menampilkan isi notifikasi pada layar terkunci. Izin yang dibutuhkan secara langsung: overlay, notification access, internet untuk updater, dan izin instalasi APK saat memilih update. Tidak ada izin aksesibilitas atau perekaman layar.

## Checklist uji HP sebelum rilis Stable
- [ ] Actions sukses; pastikan versionName 3.0-alpha.2.*. Buka setiap tab, lakukan navigasi bolak-balik, rotasi, dan ubah ukuran font.
- [ ] Beranda/diagnostik mendeteksi dan meminta izin yang sesuai; listener reconnect setelah restart jika OEM mengizinkan.
- [ ] Uji WA nyata: Buka pesan, Buka aplikasi, reply, tiga notifikasi, prioritas, gestur, avatar (Eco off).
- [ ] Uji size editor minimum/maksimum, posisi kamera, tema dan animasi. Tidak boleh kepotong atau crash.
- [ ] Game Mode menutup dan memblokir overlay lalu bisa dilanjutkan saat dimatikan.
- [ ] Cek kondisi layar mati, terkunci, izin dicabut; notifikasi privat tidak tampil.
- [ ] Monitor suhu/RAM, charging, volume/Bluetooth, laju jaringan, timer, stopwatch dan musik dengan/ tanpa Eco.
- [ ] Wallpaper JPG normal: Smart Depth otomatis/retry, preview/layer, ganti foto, tes wallpaper system. Satu proses, tanpa AI berjalan terus.
- [ ] Widget jam/tanggal/baterai lama, theme preview, backup/restore tanpa konten pesan atau foto.
- [ ] Bandingkan versi lama vs Alpha2: penggunaan RAM dan baterai pada 30 menit penggunaan serupa dan standby. Tidak menjanjikan angka hemat sebelum pengukuran nyata.
- [ ] Uji updater dari satu APK signed ke build signed berikutnya dengan versionCode lebih tinggi. Uji channel, jaringan gagal, APK tidak sesuai, dan konfirmasi install.
 
## Roadmap yang belum lengkap
- Morphing perpindahan state dan penyempurnaan material optik; efek kaca sekarang simulasi native berlapis, bukan blur/refraction layar dari aplikasi lain.
- Live Activity otomatis tambahan (volume, headset, panggilan), timer yang bertahan setelah proses dihentikan, data jaringan kontinu opsional.
- Widget cuaca, analog, foto, musik, shortcut, kalender agenda, monitoring berkelanjutan.
- Studio multi-preset tema, import/export preset khusus dan otomatis terang/gelap lebih lengkap.
- Game Mode deteksi otomatis, pengujian firmware dan pengukuran efisiensi yang terukur.
- Lock screen custom, posisi jam kedalaman otomatis, lirik sinkron dan notifikasi lock screen tetap eksperimen terpisah. Jangan mengganti sistem kunci keamanan Android.
