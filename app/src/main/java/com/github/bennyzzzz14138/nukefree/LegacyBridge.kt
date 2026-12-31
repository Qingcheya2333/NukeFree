package com.github.bennyzzzz14138.nukefree

import android.app.Activity
import android.content.Context
import android.widget.FrameLayout
import android.widget.TextView
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * 旧版 Xposed API（82-93）兼容入口。
 * 新框架（API 102）会读 META-INF/xposed/java_init.list 走 NukeFreeEntry；
 * 旧框架读 assets/xposed_init 走本类。两入口并存互不干扰。
 * 本类只装低风险 hook：长按菜单 + 齿轮 + 设置弹窗，保证旧框架下可用。
 */
class NukeFreeLegacy : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.tencent.mm") return
        val cl = lpparam.classLoader
        log("legacy entry loaded for ${WxHookMap.HOST_VERSION}")
        runCatching {
            val launcher = XposedHelpers.findClassIfExists(WxHookMap.LAUNCHER_UI, cl) ?: return
            val m = XposedHelpers.findMethodExactIfExists(launcher, "onCreate", Bundle::class.java) ?: return
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val act = param.thisObject as? Activity ?: return
                    scheduleMenu(act)
                }
            })
            log("legacy menu hook installed")
        }.onFailure { log("legacy hook fail: ${it.message}") }
    }

    private var attempt = 0

    private fun scheduleMenu(act: Activity) {
        attempt = 0
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        val task = object : Runnable {
            override fun run() {
                attempt++
                val decor = act.window?.decorView as? ViewGroup ?: return
                attachGear(act, decor)
                val plus = findPlus(decor)
                if (plus != null) {
                    plus.isLongClickable = true
                    plus.setOnLongClickListener { MenuDialogs.showLocalMenu(act); true }
                    log("legacy menu attached")
                    return
                }
                if (attempt < 30 && !act.isFinishing) h.postDelayed(this, 500)
            }
        }
        h.postDelayed(task, 800)
    }

    private fun attachGear(act: Activity, decor: ViewGroup) {
        if (decor.findViewWithTag<View>("nukefree_gear") != null) return
        val gear = FrameLayout(act).apply {
            tag = "nukefree_gear"
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0x1A000000); cornerRadius = 16f * act.resources.displayMetrics.density
            }
            isClickable = true
        }
        val tv = android.widget.TextView(act).apply {
            text = "⚙"; textSize = 20f; gravity = android.view.Gravity.CENTER
        }
        gear.addView(tv, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        gear.setOnClickListener { MenuDialogs.showLocalMenu(act) }
        decor.addView(gear, FrameLayout.LayoutParams(dp(act, 46f), dp(act, 46f)).apply {
            leftMargin = dp(act, 20f); bottomMargin = dp(act, 90f)
            gravity = android.view.Gravity.BOTTOM or android.view.Gravity.START
        })
    }

    private fun findPlus(root: ViewGroup): View? {
        for (i in 0 until root.childCount) {
            val v = root.getChildAt(i) ?: continue
            val d = v.contentDescription?.toString().orEmpty()
            if ((d.contains("更多") || d.contains("More") || d.contains("添加")) && !d.contains("小程序")) return v
            if (v is ViewGroup) findPlus(v)?.let { return it }
        }
        return null
    }

    private fun dp(ctx: Context, v: Float): Int =
        (v * ctx.resources.displayMetrics.density).toInt()

    private fun log(msg: String) = runCatching { XposedBridge.log("[NukeFree-Legacy] $msg") }
}
