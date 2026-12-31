package com.github.bennyzzzz14138.nukefree.skin

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * 设计稿中的 SVG 图标全部是 24×24 viewBox 的描边图标，这里按同一几何在 24 单位坐标系复刻。
 * 支持：聊天/通讯录/发现/我、加号、搜索、返回、更多、图片、表情、语音、右箭头、静音。
 */
class IconView(
    ctx: Context,
    private val icon: Icon,
    private val tint: Int = SkinTokens.TXT,
    strokeWidthPx: Float = 4f
) : View(ctx) {

    enum class Icon {
        CHAT, CONTACTS, DISCOVER, ME,
        PLUS, SEARCH, BACK, MORE, IMAGE, EMOJI, VOICE, CHEVRON, MUTE, SETTINGS
    }

    private var strokeUnits: Float = strokeWidthPx
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = tint
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun setStrokeWidthPx(v: Float) {
        strokeUnits = v
        invalidate()
    }

    fun setTint(color: Int) {
        paint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width.toFloat(), height.toFloat()) / 24f
        if (scale <= 0f) return
        canvas.save()
        canvas.scale(scale, scale)
        paint.strokeWidth = strokeUnits
        val p = Path()
        when (icon) {
            Icon.CHAT -> {
                // M4.5 6.5 A2.5 2.5 ... 聊天框
                p.moveTo(4.5f, 6.5f)
                p.arcTo(RectF(4.5f, 4f, 9.5f, 9f), 180f, 90f, false)
                p.lineTo(17f, 4f)
                p.arcTo(RectF(14.5f, 4f, 19.5f, 9f), 270f, 90f, false)
                p.lineTo(19.5f, 12.5f)
                p.lineTo(17f, 15f)
                p.lineTo(9.8f, 15f)
                p.lineTo(5f, 18.6f)
                p.close()
                canvas.drawPath(p, paint)
                canvas.drawLine(8.6f, 8.6f, 15.4f, 8.6f, paint)
                canvas.drawLine(8.6f, 11.6f, 13f, 11.6f, paint)
            }
            Icon.CONTACTS -> {
                canvas.drawCircle(9f, 8.5f, 3.1f, paint)
                p.moveTo(3.6f, 19f)
                p.cubicTo(3.6f, 15.9f, 6.1f, 14.2f, 9f, 14.2f)
                p.cubicTo(11.9f, 14.2f, 14.4f, 15.9f, 14.4f, 19f)
                canvas.drawPath(p, paint)
                p.reset(); p.moveTo(16.4f, 5.6f)
                p.cubicTo(18.4f, 7.1f, 18.4f, 9.4f, 16.4f, 10.9f)
                canvas.drawPath(p, paint)
                p.reset(); p.moveTo(17.4f, 14.6f)
                p.cubicTo(19.4f, 15.1f, 20.6f, 16.5f, 20.6f, 18.8f)
                canvas.drawPath(p, paint)
            }
            Icon.DISCOVER -> {
                canvas.drawCircle(12f, 12f, 8.4f, paint)
                p.moveTo(15.2f, 8.8f); p.lineTo(13.3f, 13.3f)
                p.lineTo(8.8f, 15.2f); p.lineTo(10.7f, 10.7f); p.close()
                canvas.drawPath(p, paint)
            }
            Icon.ME -> {
                canvas.drawCircle(12f, 12f, 8.4f, paint)
                canvas.drawCircle(12f, 9.8f, 2.7f, paint)
                p.moveTo(7.2f, 17.6f)
                p.cubicTo(7.9f, 15.4f, 9.7f, 14.2f, 12f, 14.2f)
                p.cubicTo(14.3f, 14.2f, 16.1f, 15.4f, 16.8f, 17.6f)
                canvas.drawPath(p, paint)
            }
            Icon.PLUS -> {
                canvas.drawLine(12f, 6f, 12f, 18f, paint)
                canvas.drawLine(6f, 12f, 18f, 12f, paint)
            }
            Icon.SEARCH -> {
                canvas.drawCircle(11f, 11f, 6.5f, paint)
                canvas.drawLine(16f, 16f, 20f, 20f, paint)
            }
            Icon.BACK -> {
                p.moveTo(15f, 5f); p.lineTo(8f, 12f); p.lineTo(15f, 19f)
                canvas.drawPath(p, paint)
            }
            Icon.CHEVRON -> {
                p.moveTo(9f, 5f); p.lineTo(16f, 12f); p.lineTo(9f, 19f)
                canvas.drawPath(p, paint)
            }
            Icon.MORE -> {
                val saved = paint.style
                paint.style = Paint.Style.FILL
                canvas.drawCircle(6f, 12f, 1.7f, paint)
                canvas.drawCircle(12f, 12f, 1.7f, paint)
                canvas.drawCircle(18f, 12f, 1.7f, paint)
                paint.style = saved
            }
            Icon.IMAGE -> {
                canvas.drawRoundRect(RectF(4f, 5f, 20f, 19f), 2f, 2f, paint)
                canvas.drawCircle(9f, 9.5f, 1.2f, paint)
                p.moveTo(4.5f, 17f); p.lineTo(9.5f, 12.5f)
                p.lineTo(13.5f, 16f); p.lineTo(16f, 13.5f); p.lineTo(19.5f, 17f)
                canvas.drawPath(p, paint)
            }
            Icon.EMOJI -> {
                canvas.drawCircle(12f, 12f, 8.4f, paint)
                canvas.drawCircle(8.8f, 10f, 0.6f, paint)
                canvas.drawCircle(15.2f, 10f, 0.6f, paint)
                p.moveTo(8.6f, 14.2f)
                p.cubicTo(9.5f, 15.4f, 10.6f, 16f, 12f, 16f)
                p.cubicTo(13.4f, 16f, 14.5f, 15.4f, 15.4f, 14.2f)
                canvas.drawPath(p, paint)
            }
            Icon.VOICE -> {
                canvas.drawRoundRect(RectF(9f, 3f, 15f, 14f), 3f, 3f, paint)
                p.moveTo(6f, 11f)
                p.cubicTo(6f, 14.3f, 8.7f, 17f, 12f, 17f)
                p.cubicTo(15.3f, 17f, 18f, 14.3f, 18f, 11f)
                canvas.drawPath(p, paint)
                canvas.drawLine(12f, 17f, 12f, 21f, paint)
                canvas.drawLine(9f, 21f, 15f, 21f, paint)
            }
            Icon.MUTE -> {
                p.moveTo(9f, 8f); p.lineTo(9f, 16f); p.lineTo(6f, 13.5f)
                p.lineTo(4f, 13.5f); p.lineTo(4f, 10.5f); p.lineTo(6f, 10.5f); p.close()
                canvas.drawPath(p, paint)
                p.reset(); p.moveTo(14f, 9.5f)
                p.cubicTo(15.2f, 11f, 15.2f, 12.9f, 14f, 14.5f)
                canvas.drawPath(p, paint)
                p.reset(); p.moveTo(16.5f, 7f)
                p.cubicTo(19f, 10f, 19f, 14f, 16.5f, 17f)
                canvas.drawPath(p, paint)
            }
            Icon.SETTINGS -> {
                canvas.drawCircle(12f, 12f, 3.1f, paint)
                // 齿：8 个短刻线
                for (k in 0 until 8) {
                    val ang = Math.toRadians((k * 45).toDouble())
                    val cx = 12f + (6.4f * Math.sin(ang)).toFloat()
                    val cy = 12f - (6.4f * Math.cos(ang)).toFloat()
                    val ix = 12f + (8.4f * Math.sin(ang)).toFloat()
                    val iy = 12f - (8.4f * Math.cos(ang)).toFloat()
                    canvas.drawLine(cx, cy, ix, iy, paint)
                }
            }
        }
        canvas.restore()
    }
}
