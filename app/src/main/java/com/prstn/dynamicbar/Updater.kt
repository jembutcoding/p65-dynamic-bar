package com.prstn.dynamicbar

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.ScrollView
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import java.util.concurrent.atomic.AtomicBoolean

data class ReleaseInfo(val code: Long, val name: String, val channel: String, val apk: String, val hash: String, val size: Long, val notes: String)

/** Fixed public repository only. No API token, notification data, wallpaper or device identifiers are uploaded. */
object Updater {
    const val REPO = "jembutcoding/p65-dynamic-bar"
    const val KEY_CHANNEL = "update_channel_v3"
    const val KEY_AUTO = "update_auto_check_v3"
    private const val API = "https://api.github.com/repos/$REPO/releases"
    private const val MAX_APK = 100L*1024*1024
    private val checking = AtomicBoolean(false)
    private fun prefs(c: Context) = c.getSharedPreferences(DynamicBarOverlay.PREFS_NAME,Context.MODE_PRIVATE)
    fun channel(c: Context) = if(prefs(c).getString(KEY_CHANNEL,"beta") == "stable") "stable" else "beta"
    @Suppress("DEPRECATION")
    fun installed(c: Context): Long {
        val p = c.packageManager.getPackageInfo(c.packageName,0)
        return if(Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()
    }
    @Suppress("DEPRECATION")
    fun versionName(c: Context) = c.packageManager.getPackageInfo(c.packageName,0).versionName ?: "unknown"
    private fun allowedUrl(url: URL, api: Boolean): Boolean {
        if (url.protocol != "https" || url.userInfo != null || (url.port != -1 && url.port != 443)) return false
        return if(api) url.host.equals("api.github.com",true) && url.path.startsWith("/repos/$REPO/releases")
        else (url.host.equals("github.com",true) && url.path.startsWith("/$REPO/releases/download/")) ||
            url.host.equals("release-assets.githubusercontent.com",true) || url.host.equals("objects.githubusercontent.com",true)
    }
    private fun connect(raw: String, api: Boolean = false): HttpsURLConnection {
        var u = URL(raw)
        repeat(5) {
            require(allowedUrl(u,api)) { "Alamat update tidak diizinkan." }
            val c = u.openConnection() as HttpsURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 12000
            c.readTimeout = 18000
            c.setRequestProperty("User-Agent","P65-Liquid-Suite-Updater")
            c.setRequestProperty("Accept",if(api) "application/vnd.github+json" else "application/octet-stream")
            val code = c.responseCode
            if (code in 300..399) {
                val location = c.getHeaderField("Location")
                c.disconnect()
                require(!location.isNullOrBlank()) { "Redirect update tidak valid." }
                u = URL(u,location)
            } else {
                if (code != 200) { c.disconnect(); throw IllegalStateException("Server update: HTTP $code") }
                return c
            }
        }
        throw IllegalStateException("Terlalu banyak redirect.")
    }
    private fun readText(url: String, api: Boolean, maxBytes: Int): String {
        val c = connect(url,api)
        try {
            c.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while(true) {
                    val n = input.read(buffer)
                    if(n<0) break
                    require(output.size()+n <= maxBytes) { "Metadata terlalu besar." }
                    output.write(buffer,0,n)
                }
                return output.toString("UTF-8")
            }
        } finally { c.disconnect() }
    }
    fun latest(c: Context): ReleaseInfo? {
        val channel = channel(c)
        val current = installed(c)
        // Explicit tags are immutable per build; beta artifacts are never offered on the stable channel.
        val releaseList = if(channel == "stable") {
            // GitHub latest excludes prereleases; stable remains visible even after many beta builds.
            try { JSONArray().put(JSONObject(readText("$API/latest",true,262144))) }
            catch(e: IllegalStateException) { if(e.message == "Server update: HTTP 404") JSONArray() else throw e }
        } else JSONArray(readText("$API?per_page=30",true,1024*1024))
        val candidates = mutableListOf<Pair<Long,JSONObject>>()
        for(i in 0 until releaseList.length()) {
            val release = releaseList.optJSONObject(i) ?: continue
            if(release.optBoolean("draft")) continue
            val tag = release.optString("tag_name")
            val prefix = "p65-$channel-"
            if(!tag.startsWith(prefix)) continue
            val code = tag.removePrefix(prefix).toLongOrNull() ?: continue
            if(code > current) candidates.add(code to release)
        }
        for ((code,release) in candidates.sortedByDescending { it.first }) {
            val assets = release.optJSONArray("assets") ?: continue
            var meta: JSONObject? = null; var apk: JSONObject? = null
            for(j in 0 until assets.length()) {
                val a = assets.optJSONObject(j) ?: continue
                when(a.optString("name")) { "p65-update.json" -> meta = a; "p65-update.apk" -> apk = a }
            }
            val m = meta ?: continue; val a = apk ?: continue
            val metaUrl = m.optString("browser_download_url")
            val apkUrl = a.optString("browser_download_url")
            val details = JSONObject(readText(metaUrl,false,32768))
            val hash = details.optString("sha256").lowercase()
            val size = details.optLong("size",0)
            if(details.optString("packageName") != c.packageName || details.optString("channel") != channel ||
                details.optLong("versionCode") != code || size !in 1L..MAX_APK ||
                size != a.optLong("size") || !hash.matches(Regex("[0-9a-f]{64}"))) continue
            require(allowedUrl(URL(apkUrl),false))
            return ReleaseInfo(code,details.optString("versionName",code.toString()),channel,apkUrl,hash,size,
                details.optString("notes","Pembaruan P65 Liquid Suite.").take(1200))
        }
        return null
    }
    /** Foreground-only auto check, no worker, alarm, push service or persistent polling. */
    fun maybeCheck(activity: Activity, isActive: () -> Boolean) {
        val p = prefs(activity)
        if(!p.getBoolean(KEY_AUTO,true)) return
        val key = "last_update_check_${channel(activity)}"
        val now = System.currentTimeMillis()
        val last = p.getLong(key,0L)
        if(now >= last && now-last < 12*60*60*1000L) return
        if(!checking.compareAndSet(false,true)) return
        p.edit().putLong(key,now).apply()
        val app = activity.applicationContext
        Thread {
            try {
                val update = latest(app) ?: return@Thread
                activity.runOnUiThread {
                    if(isActive() && !activity.isFinishing && !activity.isDestroyed) AlertDialog.Builder(activity)
                        .setTitle("Pembaruan tersedia")
                        .setMessage("P65 Liquid Suite ${update.name}\n\n${update.notes}")
                        .setNegativeButton("Nanti",null)
                        .setPositiveButton("Lihat update") { _,_ -> activity.startActivity(Intent(activity,UpdaterActivity::class.java)) }
                        .show()
                }
            } catch (_: Exception) { /* no notification on network failures */ }
            finally { checking.set(false) }
        }.start()
    }
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    @Suppress("DEPRECATION")
    private fun signatures(c: Context, file: File?): Set<String> {
        val pm = c.packageManager
        val flags = if(Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val info = if(file == null) pm.getPackageInfo(c.packageName,flags) else pm.getPackageArchiveInfo(file.absolutePath,flags)
            ?: throw IllegalStateException("APK tidak dapat dibaca.")
        val signatures = if(Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return signatures?.map { digest(it.toByteArray()) }?.toSet().orEmpty()
    }
    @Suppress("DEPRECATION")
    fun verify(c: Context, file: File, info: ReleaseInfo) {
        require(file.length()==info.size) { "Ukuran APK tidak cocok." }
        val sha = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(65536)
            while(true) { val n=input.read(buf); if(n<0)break; sha.update(buf,0,n) }
        }
        require(sha.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == info.hash) { "Checksum APK tidak cocok." }
        val p = c.packageManager.getPackageArchiveInfo(file.absolutePath,0) ?: error("APK tidak valid.")
        val code = if(Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()
        require(p.packageName == c.packageName && code == info.code && code > installed(c)) { "Paket atau versi APK salah." }
        val old = signatures(c,null)
        require(old.isNotEmpty() && signatures(c,file)==old) {
            "Signing key berbeda. Migrasi ke APK bertanda tangan permanen diperlukan satu kali."
        }
    }
    fun download(c: Context, info: ReleaseInfo, progress: (Int) -> Unit, cancelled: () -> Boolean): File {
        val dir = File(c.cacheDir,"updates").apply { mkdirs() }
        dir.listFiles()?.filter { it.isFile && System.currentTimeMillis()-it.lastModified()>86400000L }?.forEach { it.delete() }
        val tmp = File.createTempFile("pending-", ".apk", dir)
        val final = File(dir,"verified-${info.code}-${java.util.UUID.randomUUID()}.apk")
        var connection: HttpsURLConnection? = null
        try {
            // Unique paths prevent two Activity instances from replacing a verified file.
            val connected = connect(info.apk); connection = connected
            connected.inputStream.use { input -> tmp.outputStream().use { out ->
                val buffer=ByteArray(65536);var read=0L;var previous=-1
                while(true) {
                    if(cancelled()) error("Unduhan dibatalkan.")
                    val n=input.read(buffer);if(n<0)break
                    read+=n;require(read<=info.size && read<=MAX_APK) { "Ukuran unduhan melebihi batas." }
                    out.write(buffer,0,n)
                    val pct=(read*100/info.size).toInt()
                    if(pct!=previous) { progress(pct);previous=pct }
                }
            } }
            verify(c,tmp,info)
            require(!cancelled()) { "Unduhan dibatalkan." }
            require(tmp.renameTo(final)) { "Gagal menyimpan APK." }
            return final
        } finally { connection?.disconnect();tmp.delete() }
    }
}

class UpdaterActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var action: Button
    private lateinit var check: Button
    private var update: ReleaseInfo? = null
    private var verified: File? = null
    private var busy = false
    @Volatile private var cancelled = false
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(28,28,28,36) }
        root.addView(Button(this).apply { text="Kembali";isAllCaps=false;setOnClickListener { finish() } })
        root.addView(TextView(this).apply { text="Pusat pembaruan";textSize=26f;setTextColor(-1) })
        root.addView(TextView(this).apply { text="Terpasang: ${Updater.versionName(this@UpdaterActivity)} • ${Updater.channel(this@UpdaterActivity)}";textSize=14f;setTextColor(-1) })
        val p=getSharedPreferences(DynamicBarOverlay.PREFS_NAME,MODE_PRIVATE)
        val auto=android.widget.Switch(this).apply { text="Cek otomatis saat dibuka (maks. 2x sehari)";isChecked=p.getBoolean(Updater.KEY_AUTO,true);setOnCheckedChangeListener { _,v -> p.edit().putBoolean(Updater.KEY_AUTO,v).apply() } }
        root.addView(auto)
        root.addView(Button(this).apply {
            text="Ganti channel Beta / Stable";isAllCaps=false
            setOnClickListener {
                if(busy)return@setOnClickListener
                AlertDialog.Builder(this@UpdaterActivity).setTitle("Pilih channel")
                    .setItems(arrayOf("Beta","Stable")) { _,i ->
                        p.edit().putString(Updater.KEY_CHANNEL,if(i==0)"beta" else "stable").apply()
                        recreate()
                    }.show()
            }
        })
        status=TextView(this).apply { textSize=16f;setTextColor(-1);setPadding(0,24,0,24) }
        root.addView(status)
        progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { max=100;visibility=android.view.View.GONE }
        root.addView(progress)
        check=Button(this).apply { text="Cek pembaruan";isAllCaps=false;setOnClickListener { loadRelease() } }
        root.addView(check)
        action=Button(this).apply { text="Unduh & verifikasi APK";isAllCaps=false;isEnabled=false;setOnClickListener {
            if(verified!=null) install() else fetch()
        } }
        root.addView(action)
        root.addView(TextView(this).apply { text="Versi baru hanya dipasang setelah verifikasi paket, versi, checksum, dan tanda tangan APK. Android tetap meminta konfirmasi pemasangan.";textSize=13f;setTextColor(0xFFBACDDA.toInt());setPadding(0,16,0,0) })
        setContentView(ScrollView(this).apply { addView(root) })
        loadRelease()
    }
    private fun state(working:Boolean) { busy=working;check.isEnabled=!working;action.isEnabled=!working&&update!=null }
    private fun loadRelease() {
        if(busy)return
        verified=null;update=null;action.text="Unduh & verifikasi APK";state(true)
        status.text="Memeriksa GitHub Releases…"
        Thread {
            val result=runCatching { Updater.latest(applicationContext) }
            runOnUiThread {
                if(isDestroyed || isFinishing)return@runOnUiThread
                update=result.getOrNull()
                status.text=result.fold({ item -> if(item==null) "Belum ada pembaruan bertanda tangan pada channel ini."
                    else "${item.name}\n${item.size/1024} KB\n\n${item.notes}" },{ it.message ?: "Gagal memeriksa update." })
                state(false)
            }
        }.start()
    }
    private fun fetch() {
        val release=update ?: return
        if(busy)return
        cancelled=false;state(true);progress.visibility=android.view.View.VISIBLE;progress.progress=0
        status.text="Mengunduh…"
        Thread {
            val result=runCatching { Updater.download(applicationContext,release,{p->
                runOnUiThread { if(!isDestroyed && !isFinishing) { progress.progress=p;status.text="Mengunduh $p%" } }
            },{cancelled}) }
            runOnUiThread {
                if(isDestroyed || isFinishing)return@runOnUiThread
                verified=result.getOrNull();progress.visibility=android.view.View.GONE
                status.text=result.fold({"APK terverifikasi. Tekan Pasang pembaruan."},{it.message ?: "Unduhan gagal."})
                action.text=if(verified!=null)"Pasang pembaruan" else "Unduh & verifikasi APK"
                state(false)
            }
        }.start()
    }
    private fun install() {
        val file=verified ?: return
        if(!packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(this).setTitle("Izin pemasangan APK")
                .setMessage("Android memerlukan persetujuan untuk memasang pembaruan dari P65 Liquid Suite. Berikan izin hanya jika kamu mempercayai APK ini.")
                .setNegativeButton("Batal",null).setPositiveButton("Buka pengaturan") { _,_ ->
                    try { startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName"))) }
                    catch (_: RuntimeException) { status.text="Buka pengaturan pemasangan aplikasi dari sumber ini." }
                }.show()
            return
        }
        try {
            val uri=FileProvider.getUriForFile(this,"$packageName.updates",file)
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: RuntimeException) { status.text="Android tidak dapat membuka pemasang APK." }
    }
    override fun onDestroy() { cancelled=true;super.onDestroy() }
}
