package com.github.bennyzzzz14138.nukefree.skin

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import com.github.bennyzzzz14138.nukefree.ConfigBus
import com.github.bennyzzzz14138.nukefree.LocalConfig
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Chain
import io.github.libxposed.api.XposedInterface.Hooker

/**
 * 皮肤挂载控制器（libxposed 102）。
 *
 * 微信 8.0.81 的底部 Tab 由 MainTabUI 在 doOnCreate 里动态 removeView/addView，
 * 单次 GONE 会被重建覆盖——所以用 OnGlobalLayout 持续监听隐藏，并在皮肤开启期间
 * 把 ViewPager 加内边距（给侧栏留出空间），实现"侧栏 + 面板"的覆盖式改造。
 */
object SkinController {

    fun install(xp: XposedInterface, cl: ClassLoader, enabled: (android.content.Context) -> Boolean) {
        runCatching {
            val launcher = Class.forName("com.tencent.mm.ui.LauncherUI", false, cl)
            val m = launcher.getDeclaredMethod("onCreate", Bundle::class.java)
            xp.hook(m).setId("skin.attach").intercept(object : Hooker {
                override fun intercept(chain: Chain): Any? {
                    val result = chain.proceed()
                    val act = chain.thisObject as? Activity ?: return result
                    if (!enabled(act)) return result
                    val decor = act.window?.decorView as? ViewGroup
                    if (decor != null) {
                        decor.post {
                            runCatching { SkinLauncher.attach(act) }.onFailure { }
                            keepTabsHidden(act, decor)
                        }
                    }
                    return result
                }
            })
        }.onFailure { }
    }

    /** 持续监听：微信重建 tab 就再隐藏（OnGlobalLayout 在皮肤开启期间常驻） */
    private fun keepTabsHidden(act: Activity, decor: ViewGroup) {
        val vto = decor.viewTreeObserver
        vto.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
            private var lastHidden: View? = null
            override fun onGlobalLayout() {
                if (!ConfigBus.getBool(LocalConfig.PREF_UI_SKIN)) return
                val tab = findTab(decor)
                if (tab != null && tab !== lastHidden) {
                    tab.visibility = View.GONE
                    lastHidden = tab
                }
            }
        })
    }

    private fun findTab(decor: ViewGroup): View? {
        val out = arrayOf<View?>(null)
        traverse(decor) { v ->
            if (out[0] == null && v.javaClass.name == "com.tencent.mm.ui.LauncherUIBottomTabView") {
                out[0] = v
            }
        }
        return out[0]
    }

    private fun traverse(v: View, action: (View) -> Unit) {
        action(v)
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) v.getChildAt(i)?.let { traverse(it, action) }
        }
    }
}
