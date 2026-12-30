package com.github.bennyzzzz14138.nukefree.skin

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue

/**
 * 用 GradientDrawable 复刻 HTML 里的圆角/描边/渐变（两色近似三色断点）。
 */
object SkinDrawables {
    fun dp(ctx: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

    fun round(ctx: Context, fill: Int, radiusDp: Float, strokeDp: Float = 0f, strokeColor: Int = Color.TRANSPARENT): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            cornerRadius = dp(ctx, radiusDp).toFloat()
            if (strokeDp > 0f) setStroke(dp(ctx, strokeDp), strokeColor)
        }

    /** HTML linear-gradient(180deg,#FFFFFF,#F7F8FA,#F2F3F5) → 两段近似 */
    fun phoneBackground(ctx: Context): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(SkinTokens.LAYER_2, Color.WHITE)).apply {
            shape = GradientDrawable.RECTANGLE
        }

    /** 绿色强调渐变 linear-gradient(135deg,#35E08A,#07C160 60%,#059B4C) → 三色 */
    fun brandGradient(): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(SkinTokens.GRAD_START, SkinTokens.GRAD_MID, SkinTokens.GRAD_END))

    /** 头像渐变（135deg 两色） */
    fun avatarGradient(colors: IntArray): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors)

    /** 侧栏/面板圆角底，带 1px 内描边近似 box-shadow inset */
    fun panelCard(ctx: Context, fill: Int, radiusDp: Float, strokeColor: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setStroke(dp(ctx, 1f), strokeColor)
        }

    /** 搜索框/输入框 */
    fun inputField(ctx: Context): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(SkinTokens.LAYER_2)
            cornerRadius = dp(ctx, 10f).toFloat()
            setStroke(dp(ctx, 1f), SkinTokens.withAlpha(Color.BLACK, 0.05f))
        }

    /** 消息气泡 */
    fun bubble(ctx: Context, isMe: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(if (isMe) Color.parseColor("#95EC69") else Color.WHITE)
            cornerRadius = dp(ctx, SkinTokens.BUBBLE_RADIUS).toFloat()
            setStroke(dp(ctx, 1f), SkinTokens.withAlpha(Color.BLACK, if (isMe) 0.06f else 0.08f))
        }

    /** 头像圆角 + 可选描边 */
    fun avatarBg(colors: IntArray, radiusPx: Int, borderPx: Int = 0): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx.toFloat()
            if (borderPx > 0) setStroke(borderPx, Color.WHITE)
        }
}
