package com.github.bennyzzzz14138.nukefree.skin

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * 皮肤挂载控制器：把浅色设计稿（侧栏 + 面板 + 动画）套到微信 8.0.81 的 LauncherUI 上。
 * 只做运行时 View 调整，不改 resources.arsc；所有调用 fail-open。
 * 由设置开关 PREF_UI_SKIN 控制，默认关闭，便于先看效果再启用。
 */
object SkinController {
    private fun log(m: String) = runCatching { XposedBridge.log("[NukeFree-Skin] $m") }

    fun install(lp: XC_LoadPackage.LoadPackageParam, enabled: (android.content.Context) -> Boolean) {
        val cl = lp.classLoader
        runCatching {
            val launcher = XposedHelpers.findClassIfExists("com.tencent.mm.ui.LauncherUI", cl) ?: return
            XposedBridge.hookMethod(
                XposedHelpers.findMethodExactIfExists(launcher, "onCreate", Bundle::class.java),
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val act = param.thisObject as? Activity ?: return
                        if (!enabled(act)) return
                        val decor = act.window?.decorView as? ViewGroup ?: return
                        decor.post {
                            runCatching {
                                hideWeChatChrome(decor)
                                SkinLauncher.attach(act)
                            }.onFailure { log("attach fail: ${it.message}") }
                        }
                    }
                }
            )
            log("skin hook installed")
        }.onFailure { log("install fail: ${it.message}") }
    }

    /** 隐藏微信原生底部 Tab（设计稿用左侧导航栏替代） */
    private fun hideWeChatChrome(decor: ViewGroup) {
        val tabClass = "com.tencent.mm.ui.LauncherUIBottomTabView"
        traverse(decor) { v ->
            if (v.javaClass.name == tabClass) {
                v.visibility = View.GONE
            }
        }
    }

    private fun traverse(v: View, action: (View) -> Unit) {
        action(v)
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) v.getChildAt(i)?.let { traverse(it, action) }
        }
    }
}
