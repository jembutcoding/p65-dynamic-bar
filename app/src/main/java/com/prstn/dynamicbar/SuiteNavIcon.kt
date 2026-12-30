package com.prstn.dynamicbar

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** A tiny native vector icon set for the five Suite tabs. */
internal class SuiteNavIcon(context: Context, private val kind: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.65f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private val rect = RectF()
    private var active = false
    fun setActive(value: Boolean) { active = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.color = if (active) Color.WHITE else 0xFFB1C8DD.toInt()
        val saved = canvas.save()
        canvas.scale(width / 24f, height / 24f)
        path.reset()
        when (kind) {
            0 -> {
                path.moveTo(3f,10f); path.lineTo(12f,3f); path.lineTo(21f,10f)
                path.lineTo(19f,10f); path.lineTo(19f,21f); path.lineTo(14.5f,21f)
                path.lineTo(14.5f,15f); path.lineTo(9.5f,15f); path.lineTo(9.5f,21f)
                path.lineTo(5f,21f); path.lineTo(5f,10f); path.close()
                canvas.drawPath(path, paint)
            }
            1 -> {
                rect.set(2f,6f,22f,18f)
                canvas.drawRoundRect(rect,6f,6f,paint)
                canvas.drawCircle(12f,12f,2.4f,paint)
                canvas.drawLine(5f,12f,7.3f,12f,paint); canvas.drawLine(16.7f,12f,19f,12f,paint)
            }
            2 -> for (x in 0..1) for (y in 0..1) {
                rect.set(3f+x*10f,3f+y*10f,11f+x*10f,11f+y*10f)
                canvas.drawRoundRect(rect,2f,2f,paint)
            }
            3 -> {
                path.moveTo(12f,2.5f); path.lineTo(21.5f,8.5f); path.lineTo(12f,14.5f)
                path.lineTo(2.5f,8.5f); path.close(); canvas.drawPath(path,paint)
                path.reset(); path.moveTo(2.5f,13.5f); path.lineTo(12f,19.5f); path.lineTo(21.5f,13.5f)
                canvas.drawPath(path,paint)
            }
            else -> {
                canvas.drawCircle(5f,12f,1.55f,paint); canvas.drawCircle(12f,12f,1.55f,paint); canvas.drawCircle(19f,12f,1.55f,paint)
            }
        }
        canvas.restoreToCount(saved)
    }
}
