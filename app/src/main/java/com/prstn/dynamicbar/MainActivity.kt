package com.prstn.dynamicbar

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat

class MainActivity : Activity() {

    private lateinit var overlayStatus: TextView
    private lateinit var notifStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(DynamicBarOverlay.PREFS_NAME, Context.MODE_PRIVATE)
        val savedOffset = prefs.getInt(DynamicBarOverlay.KEY_OFFSET_Y, 8)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0B0F"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(32))
        }

        val title = TextView(this).apply {
            text = "P65 Dynamic Bar"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val subtitle = TextView(this).apply {
            text = "Pop-up notifikasi WhatsApp & Instagram"
            textSize = 13f
            setTextColor(Color.parseColor("#9A9AA6"))
            setPadding(0, dp(4), 0, dp(22))
        }
        root.addView(title)
        root.addView(subtitle)

        // Card 1: Izin Overlay
        overlayStatus = TextView(this).apply { textSize = 13f }
        root.addView(
            makeCard(
                heading = "1. Tampil di Atas Aplikasi",
                statusView = overlayStatus,
                buttonText = "Buka Izin Overlay",
                btnColor = "#2563EB"
            ) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        )

        // Card 2: Izin Notifikasi
        notifStatus = TextView(this).apply { textSize = 13f }
        root.addView(
            makeCard(
                heading = "2. Akses Notifikasi",
                statusView = notifStatus,
                buttonText = "Buka Akses Notifikasi",
                btnColor = "#7C3AED"
            ) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        )

        // Card 3: Posisi kamera & Test Pop-up
        val adjustCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#16161C"))
                setStroke(dp(1), Color.parseColor("#2A2A34"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val offsetLabel = TextView(this).apply {
            text = "Posisi dari atas layar: $savedOffset dp"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(8))
        }

        val seekBar = SeekBar(this).apply {
            max = 50
            progress = savedOffset
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    offsetLabel.text = "Posisi dari atas layar: $value dp"
                    prefs.edit().putInt(DynamicBarOverlay.KEY_OFFSET_Y, value).apply()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }

        val testWa = makeSmallButton("Test WA", "#25D366") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Aktifkan izin overlay dulu!", Toast.LENGTH_SHORT).show()
                return@makeSmallButton
            }
            DynamicBarOverlay.show(
                context = this,
                appType = "WA",
                appName = "WhatsApp",
                sender = "Test WA",
                message = "Halo, pop-up Dynamic Bar sudah jalan!"
            )
        }

        val spacer = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), 1)
        }

        val testIg = makeSmallButton("Test IG", "#DD2A7B") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Aktifkan izin overlay dulu!", Toast.LENGTH_SHORT).show()
                return@makeSmallButton
            }
            DynamicBarOverlay.show(
                context = this,
                appType = "IG",
                appName = "Instagram",
                sender = "prstn.demo",
                message = "mengirim pesan baru ke kamu"
            )
        }

        btnRow.addView(testWa)
        btnRow.addView(spacer)
        btnRow.addView(testIg)

        adjustCard.addView(offsetLabel)
        adjustCard.addView(seekBar)
        adjustCard.addView(btnRow)
        root.addView(adjustCard)

        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        updateStatuses()
    }

    private fun updateStatuses() {
        val overlayOk = Settings.canDrawOverlays(this)
        overlayStatus.text = if (overlayOk) "Status: Aktif ✓" else "Status: Belum aktif"
        overlayStatus.setTextColor(Color.parseColor(if (overlayOk) "#22C55E" else "#F87171"))

        val notifOk = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        notifStatus.text = if (notifOk) "Status: Aktif ✓" else "Status: Belum aktif"
        notifStatus.setTextColor(Color.parseColor(if (notifOk) "#22C55E" else "#F87171"))
    }

    private fun makeCard(
        heading: String,
        statusView: TextView,
        buttonText: String,
        btnColor: String,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#16161C"))
                setStroke(dp(1), Color.parseColor("#2A2A34"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }

            addView(TextView(context).apply {
                text = heading
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            statusView.setPadding(0, dp(4), 0, dp(12))
            addView(statusView)

            addView(Button(context).apply {
                text = buttonText
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(Color.parseColor(btnColor))
                }
                setOnClickListener { onClick() }
            })
        }
    }

    private fun makeSmallButton(label: String, colorHex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor(colorHex))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
