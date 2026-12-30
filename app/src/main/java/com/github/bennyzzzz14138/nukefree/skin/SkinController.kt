package com.github.bennyzzzz14138.nukefree.skin

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import com.github.bennyzzzz14138.nukefree.NukeFreeEntry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Chain
import io.github.libxposed.api.XposedInterface.Hooker

/**
 * 皮肤挂载控制器（libxposed 102）：把浅色设计稿套到微信 LauncherUI 上。
 * 只做运行时 View 调整；开关由 RemotePreferences 的 PREF_UI_SKIN 控制。
 */
object SkinController {
    private fun log(m: String) = runCatching { }

    fun install(xp: XposedInterface, cl: ClassLoader, enabled: (android.content.Context) -> Boolean) {
        runCatching {
            val launcher = Class.forName("com.tencent.mm.ui.LauncherUI", false, cl)
            val m = launcher.getDeclaredMethod("onCreate", Bundle::class.java)
            xp.hook(m).setId("skin.attach").intercept(object : Hooker {
                override fun intercept(chain: Chain): Any? {
                    val act = chain.thisObject as? Activity ?: return chain.proceed()
                    if (!enabled(act)) return chain.proceed()
                    val decor = act.window?.decorView as? ViewGroup
                    if (decor != null) {
                        decor.post {
                            runCatching {
                                hideWeChatChrome(decor)
                                SkinLauncher.attach(act)
                            }.onFailure { /* fail-open */ }
                        }
                    }
                    return chain.proceed()
                }
            })
        }.onFailure { /* fail-open */ }
    }

    private fun hideWeChatChrome(decor: ViewGroup) {
        val tabClass = "com.tencent.mm.ui.LauncherUIBottomTabView"
        traverse(decor) { v ->
            if (v.javaClass.name == tabClass) v.visibility = View.GONE
        }
    }

    private fun traverse(v: View, action: (View) -> Unit) {
        action(v)
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) v.getChildAt(i)?.let { traverse(it, action) }
        }
    }
}
