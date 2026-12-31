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
 * 覆盖式改造：
 *  1) 持续隐藏微信底栏（MainTabUI 会重建 tab，用 OnGlobalLayout 常驻隐藏）
 *  2) 左侧导航栏 + 面板外壳（SkinLauncher）
 *  3) 会话行替换：hook t2.getView 及其子类，返回设计稿行视图，
 *     点击走 LauncherUI.startChatting(username) 原生入口
 */
object SkinController {

    fun install(xp: XposedInterface, cl: ClassLoader, enabled: (android.content.Context) -> Boolean) {
        // A) LauncherUI.onCreate：延迟装配外壳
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

        // B) 会话行替换：hook t2.getView（基类覆盖所有子类的未覆写调用）+ 子类覆写版
        runCatching {
            val t2 = Class.forName("com.tencent.mm.ui.conversation.t2", false, cl)
            val gv = t2.getDeclaredMethod("getView",
                Int::class.javaPrimitiveType, View::class.java, ViewGroup::class.java)
            xp.hook(gv).setId("skin.convrow.t2").intercept(object : Hooker {
                override fun intercept(chain: Chain): Any? {
                    if (!enabledFor(chain)) return chain.proceed()
                    val pos = chain.args[0] as Int
                    val row = SkinLauncher.replaceConversationRow(chain, pos)
                    return row ?: chain.proceed()
                }
            })
            for (sub in listOf("c9", "k", "v0", "xb")) {
                runCatching {
                    val c = Class.forName("com.tencent.mm.ui.conversation.$sub", false, cl)
                    val sm = c.getDeclaredMethod("getView",
                        Int::class.javaPrimitiveType, View::class.java, ViewGroup::class.java)
                    xp.hook(sm).setId("skin.convrow.$sub").intercept(object : Hooker {
                        override fun intercept(chain: Chain): Any? {
                            if (!enabledFor(chain)) return chain.proceed()
                            val pos = chain.args[0] as Int
                            val row = SkinLauncher.replaceConversationRow(chain, pos)
                            return row ?: chain.proceed()
                        }
                    })
                }.onFailure { }
            }
        }.onFailure { }
    }

    /** 皮肤开关读取（微信侧配置文件） */
    private fun enabledFor(chain: Chain): Boolean =
        ConfigBus.getBool(LocalConfig.PREF_UI_SKIN)

    /** 持续隐藏底栏（微信会重建 tab） */
    private fun keepTabsHidden(act: Activity, decor: ViewGroup) {
        decor.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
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
