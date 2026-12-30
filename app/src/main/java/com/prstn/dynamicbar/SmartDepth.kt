package com.prstn.dynamicbar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.util.concurrent.atomic.AtomicBoolean

/** One-shot on-device subject separation. Invoked on a worker thread only, never by the wallpaper service. */
object SmartDepth {
    private val running = AtomicBoolean(false)
    fun generate(context: Context): String {
        if (!running.compareAndSet(false,true)) return "Smart Depth sedang berjalan."
        var original: Bitmap? = null
        var input: Bitmap? = null
        var output: Bitmap? = null
        var segmenter: com.google.mlkit.vision.segmentation.subject.SubjectSegmenter? = null
        try {
            val p = ClockSettings.prefs(context)
            val revision = p.getLong(ClockSettings.REVISION,0L)
            val picture = ClockAssets.file(context,false)
            if (!picture.exists()) return "Pilih wallpaper terlebih dahulu."
            val decoded = BitmapFactory.decodeFile(picture.absolutePath) ?: return "Wallpaper tidak dapat dibaca."
            original = decoded
            val scale = minOf(1f, 1024f/maxOf(decoded.width,decoded.height))
            val prepared = if (scale < 1f) Bitmap.createScaledBitmap(decoded,
                (decoded.width*scale).toInt().coerceAtLeast(1),(decoded.height*scale).toInt().coerceAtLeast(1),true) else decoded
            input = prepared
            if (prepared !== decoded) { decoded.recycle(); original = null }
            val options = SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
            val client = SubjectSegmentation.getClient(options)
            segmenter = client
            val result = Tasks.await(client.process(InputImage.fromBitmap(prepared,0)))
            val foreground = result.foregroundBitmap ?: return "Model belum siap atau subjek belum terdeteksi. Coba lagi."
            output = foreground
            // A transparent result must preserve the full framing; never stretch a cropped subject.
            if (foreground.width != prepared.width || foreground.height != prepared.height || !foreground.hasAlpha())
                return "Hasil segmentasi tidak sesuai framing. Pilih foto lain atau layer manual."
            // Sample alpha sparsely to reject empty/fully opaque results without a full-size pixel array.
            var visible = 0; var empty = 0; var count = 0
            val stepX = (foreground.width/40).coerceAtLeast(1); val stepY = (foreground.height/40).coerceAtLeast(1)
            for (y in 0 until foreground.height step stepY) for (x in 0 until foreground.width step stepX) {
                val a = android.graphics.Color.alpha(foreground.getPixel(x,y)); count++
                if (a > 170) visible++
                if (a < 70) empty++
            }
            if (count == 0 || visible < count/40 || empty < count/40)
                return "Tidak menemukan pemisahan subjek yang cukup jelas. Coba foto lain."
            return if (ClockAssets.saveSmartLayer(context,foreground,revision)) "Smart Depth aktif. Atur posisi jam pada preview."
            else "Wallpaper berubah atau penyimpanan gagal. Jalankan Smart Depth lagi."
        } catch (_: OutOfMemoryError) {
            return "Memori tidak cukup untuk Smart Depth. Coba foto lain."
        } catch (_: Exception) {
            return "Smart Depth belum siap. Pastikan Google Play services tersedia dan model selesai diunduh, lalu coba lagi."
        } finally {
            try { segmenter?.close() } catch (_: Exception) {}
            if (output != null && output !== input && output !== original) output.recycle()
            if (input != null && input !== original) input.recycle()
            original?.recycle()
            running.set(false)
        }
    }
}
