package com.prstn.dynamicbar

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Only launched by a direct tap on a reply action supplied by the source notification. */
class ReplyActivity : Activity() {
    companion object { @Volatile var visible = false }
    private var returnToQueue = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (DynamicBarOverlay.privateScreen(this)) { finish(); return }
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val key = intent.getStringExtra("notification_key").orEmpty()
        val item = DynamicBarOverlay.replyItem(this, key)
        if (item == null) { DynamicBarOverlay.finishReply(this, false); finish(); return }
        val prefs = getSharedPreferences(DynamicBarOverlay.PREFS_NAME, MODE_PRIVATE)
        val style = GlassAppearance.load(prefs, this)
        val reveal = prefs.getBoolean(DynamicBarOverlay.KEY_MESSAGE, true)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = LiquidGlassDrawable(resources.displayMetrics.density, style.accent(item.source.short), style)
        }
        root.addView(TextView(this).apply { text = "Balas • ${item.source.name}"; textSize = 19f; setTextColor(Color.WHITE) })
        if (reveal) root.addView(TextView(this).apply { text = item.sender; textSize = 14f; setTextColor(Color.WHITE) })
        val entry = EditText(this).apply { hint = "Tulis balasan…"; setTextColor(Color.WHITE); setHintTextColor(0xFFBCC9D1.toInt()); minLines = 2; maxLines = 4; isSaveEnabled = false }
        root.addView(entry)
        root.addView(Button(this).apply {
            text = "Kirim balasan"; isAllCaps = false
            setOnClickListener {
                if (entry.text.isBlank()) { entry.error = "Tulis pesan dahulu"; return@setOnClickListener }
                if (DynamicBarOverlay.sendReply(this@ReplyActivity, key, entry.text.toString())) {
                    returnToQueue = true
                    entry.text.clear()
                    Toast.makeText(this@ReplyActivity, "Balasan diserahkan ke aplikasi asal.", Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    Toast.makeText(this@ReplyActivity, "Balasan tidak dapat dikirim. Buka aplikasi asal.", Toast.LENGTH_LONG).show()
                }
            }
        })
        root.addView(Button(this).apply { text = "Batal"; isAllCaps = false; setOnClickListener { returnToQueue = true; finish() } })
        setContentView(root)
    }
    override fun onStart() { super.onStart(); visible = true }
    @Suppress("DEPRECATION")
    override fun onBackPressed() { returnToQueue = true; finish() }
    override fun onStop() {
        visible = false
        DynamicBarOverlay.finishReply(this, returnToQueue && isFinishing)
        super.onStop()
        if (!isFinishing) finish()
    }
    override fun onDestroy() {
        visible = false
        super.onDestroy()
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
