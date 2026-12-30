package com.github.bennyzzzz14138.nukefree.skin

import android.content.Context
import android.graphics.Color
import android.util.TypedValue

/**
 * 浅色皮肤设计令牌 —— 数值取自用户提供的 HTML 设计稿（390×844 画布）。
 * 所有 px 值按 390 宽基准，运行时按屏幕宽度缩放（scale = screenWidth / 390f）。
 */
object SkinTokens {
    // 颜色
    val BG = Color.parseColor("#F7F8FA")
    val RAIL = Color.parseColor("#FFFFFF")
    val LAYER = Color.parseColor("#FFFFFF")
    val LAYER_2 = Color.parseColor("#F2F3F5")
    val LINE = Color.parseColor("#14000000")        // rgba(0,0,0,.08)
    val TXT = Color.parseColor("#1D2129")
    val TXT_2 = Color.parseColor("#4E5969")
    val TXT_3 = Color.parseColor("#86909C")
    val GREEN = Color.parseColor("#07C160")
    val RED = Color.parseColor("#FA5151")

    // 强调绿渐变（两色近似三色断点）
    val GRAD_START = Color.parseColor("#35E08A")
    val GRAD_MID = Color.parseColor("#07C160")
    val GRAD_END = Color.parseColor("#059B4C")

    // 头像调色板（HTML pickColor 同源）
    val AVATAR_PALETTE = arrayOf(
        intArrayOf(0xFF6E7BFF.toInt(), 0xFF4956E3.toInt()),
        intArrayOf(0xFFFF9F45.toInt(), 0xFFF2652E.toInt()),
        intArrayOf(0xFF28C76F.toInt(), 0xFF0E9E56.toInt()),
        intArrayOf(0xFF3EA0FF.toInt(), 0xFF1F6BD8.toInt()),
        intArrayOf(0xFFFF7AB6.toInt(), 0xFFD8458B.toInt()),
        intArrayOf(0xFF9B6CFF.toInt(), 0xFF6E3FD6.toInt())
    )
    val AVATAR_SELF = intArrayOf(0xFFFFD3A8.toInt(), 0xFFFF7A93.toInt())
    val ME_CARD_AVATAR = intArrayOf(0xFFFFD3A8.toInt(), 0xFFFF7A93.toInt())

    // 尺寸（390 基准，dp 值随 scale 缩放）
    const val BASE_WIDTH = 390f
    const val APP_MARGIN_H = 10f
    const val APP_MARGIN_BOTTOM = 12f
    const val RAIL_WIDTH_COLLAPSED = 74f
    const val RAIL_WIDTH_EXPANDED = 186f
    const val RAIL_RADIUS = 26f
    const val RAIL_PADDING_V = 12f
    const val RAIL_PADDING_H = 9f
    const val RAIL_TOP_HEIGHT = 42f
    const val LOGO_SIZE = 34f
    const val NAV_ITEM_HEIGHT = 48f
    const val NAV_STEP = 52f
    const val PANEL_RADIUS = 26f
    const val ROW_HEIGHT = 60f
    const val AVATAR_SIZE = 42f
    const val AVATAR_SMALL = 34f
    const val AVATAR_RADIUS = 12f
    const val BUBBLE_RADIUS = 13f
    const val MSG_AVATAR = 32f
    const val CHAT_HEAD_HEIGHT = 52f
    const val INPUT_HEIGHT = 54f
    const val PILL_MIN_WIDTH = 17f
    const val PILL_HEIGHT = 17f
    const val PLUS_BTN_SIZE = 34f
    const val RADIAL_MENU_WIDTH = 180f

    // 动画时长/曲线（照抄 CSS）
    const val DUR_RAIL = 600L
    const val DUR_NAV_HIGHLIGHT = 500L
    const val DUR_MENU_DROP = 500L
    const val DUR_ITEM_RISE = 420L
    const val DUR_MSG_SPRING = 640L
    const val DUR_MSG_STAGGER = 58L
    const val DUR_DOT_BLINK = 1100L
    const val DUR_CHAT_SLIDE = 420L
    const val DUR_PANEL_PUSH = 420L
    const val DUR_RADIAL_OPEN = 320L
    const val DUR_RADIAL_CLOSE = 280L
    const val DUR_TYPING_STATE = 200L

    // 缓动：spring = cubic-bezier(.22,1.2,.28,1)；spring-out = cubic-bezier(.175,.885,.32,1.275)
    val SPRING = floatArrayOf(0.22f, 1.2f, 0.28f, 1f)
    val SPRING_OUT = floatArrayOf(0.175f, 0.885f, 0.32f, 1.275f)
    val EASE = floatArrayOf(0.4f, 0f, 0.2f, 1f)

    // 颜色工具
    fun withAlpha(color: Int, alphaFraction: Float): Int =
        (color and 0x00FFFFFF) or ((alphaFraction.coerceIn(0f, 1f) * 255f).toInt() shl 24)

    fun dp(ctx: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

    fun avatarColors(name: String): IntArray {
        var h = 0
        for (ch in name) h += ch.code
        return AVATAR_PALETTE[Math.floorMod(h, AVATAR_PALETTE.size)]
    }
}
