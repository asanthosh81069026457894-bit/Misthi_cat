package com.mishti.cat

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

class CatView(c: Context) : View(c) {
    companion object { const val IDLE = 0; const val LISTENING = 1; const val THINKING = 2; const val TALKING = 3 }
    @Volatile var state = IDLE
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val fur = 0xFFF4A259.toInt()
    private val dark = 0xFF2B2118.toInt()

    private fun tri(cv: Canvas, a: Float, b: Float, c: Float, d: Float, e: Float, f: Float, col: Int) {
        path.reset(); path.moveTo(a, b); path.lineTo(c, d); path.lineTo(e, f); path.close()
        p.style = Paint.Style.FILL; p.color = col; cv.drawPath(path, p)
    }

    override fun onDraw(cv: Canvas) {
        val t = SystemClock.uptimeMillis() / 1000f
        val w = width.toFloat()
        val cx = w / 2; val cy = height * 0.5f; val r = w * 0.32f
        // tail
        p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.07f; p.strokeCap = Paint.Cap.ROUND
        p.color = 0xFFDC8434.toInt()
        cv.drawLine(cx + r * 0.6f, cy + r * 1.3f, cx + r * 1.2f + sin(t * 3) * w * 0.05f, cy + r * 0.5f, p)
        // body
        p.style = Paint.Style.FILL; p.color = fur
        cv.drawOval(cx - r * 0.8f, cy + r * 0.6f, cx + r * 0.8f, cy + r * 1.6f, p)
        // head (tilts / bobs by state)
        cv.save()
        cv.rotate(if (state == LISTENING) -8f else if (state == THINKING) 6f else 0f, cx, cy + r)
        if (state == TALKING) cv.translate(0f, sin(t * 14) * w * 0.01f)
        val up = if (state == LISTENING) -r * 0.15f else 0f
        tri(cv, cx - r * 0.95f, cy - r * 0.1f, cx - r * 0.7f, cy - r * 1.3f + up, cx - r * 0.1f, cy - r * 0.8f, fur)
        tri(cv, cx + r * 0.95f, cy - r * 0.1f, cx + r * 0.7f, cy - r * 1.3f + up, cx + r * 0.1f, cy - r * 0.8f, fur)
        p.color = fur; cv.drawCircle(cx, cy, r, p)
        // eyes
        val blink = (t % 4.5f) in 4.3f..4.42f
        val look = if (state == THINKING) sin(t * 4) * r * 0.12f else 0f
        val eh = if (blink) r * 0.03f else r * (if (state == LISTENING) 0.24f else 0.2f)
        p.color = dark
        cv.drawOval(cx - r * 0.5f + look - r * 0.1f, cy - r * 0.15f - eh, cx - r * 0.5f + look + r * 0.1f, cy - r * 0.15f + eh, p)
        cv.drawOval(cx + r * 0.5f + look - r * 0.1f, cy - r * 0.15f - eh, cx + r * 0.5f + look + r * 0.1f, cy - r * 0.15f + eh, p)
        // nose
        tri(cv, cx - r * 0.1f, cy + r * 0.15f, cx + r * 0.1f, cy + r * 0.15f, cx, cy + r * 0.3f, 0xFFE57C8A.toInt())
        // mouth
        if (state == TALKING) {
            val open = 0.25f + abs(sin(t * 12)) * 0.75f
            p.style = Paint.Style.FILL; p.color = 0xFF7A2E2E.toInt()
            cv.drawOval(cx - r * 0.13f, cy + r * 0.36f, cx + r * 0.13f, cy + r * (0.36f + 0.28f * open), p)
        } else {
            p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.015f; p.color = dark
            cv.drawArc(cx - r * 0.2f, cy + r * 0.25f, cx, cy + r * 0.5f, 0f, 160f, false, p)
            cv.drawArc(cx, cy + r * 0.25f, cx + r * 0.2f, cy + r * 0.5f, 20f, 160f, false, p)
        }
        // whiskers
        p.strokeWidth = w * 0.01f; p.color = dark
        cv.drawLine(cx - r * 0.45f, cy + r * 0.3f, cx - r * 1.05f, cy + r * 0.2f, p)
        cv.drawLine(cx - r * 0.45f, cy + r * 0.4f, cx - r * 1.05f, cy + r * 0.5f, p)
        cv.drawLine(cx + r * 0.45f, cy + r * 0.3f, cx + r * 1.05f, cy + r * 0.2f, p)
        cv.drawLine(cx + r * 0.45f, cy + r * 0.4f, cx + r * 1.05f, cy + r * 0.5f, p)
        cv.restore()
        postInvalidateOnAnimation()
    }
}
