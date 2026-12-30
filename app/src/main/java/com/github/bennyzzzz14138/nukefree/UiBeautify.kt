package com.github.bennyzzzz14138.nukefree

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * NukeFree UI 美化模块 —— 适配微信 8.0.81 (3240)。
 *
 * 实现思路：不修改微信 resources.arsc / 不走资源替换（易触发完整性校验），
 * 而是在 Activity.onCreate / onResume 后对已创建的 View 树做温和的运行时覆盖：
 *  1) 状态栏 / 导航栏配色（主题色跟随）
 *  2) 聊天页背景：纯色 或 本地图片（用户选图，存本机路径）
 *  3) 底栏/图标着色与强调色 tint
 *  4) 启动页自定义背景
 *
 * 全部 fail-open；关闭开关后恢复系统默认（重启当前页生效）。
 * 只影响本机显示，不触碰聊天数据库与服务器。
 */
object UiBeautify {

    /** 预设主题：key -> [状态栏色, 强调色, 聊天背景色] */
    val THEMES = mapOf(
        "default" to intArrayOf(0, 0, 0),          // 0 = 不干预
        "midnight" to intArrayOf(0xFF12141A.toInt(), 0xFF4FC3F7.toInt(), 0xFF15181F.toInt()),
        "sakura" to intArrayOf(0xFFFFE4EC.toInt(), 0xFFE91E63.toInt(), 0xFFFFF3F7.toInt()),
        "mint" to intArrayOf(0xFFE0F7F0.toInt(), 0xFF00BFA5.toInt(), 0xFFF2FBF8.toInt()),
        "amber" to intArrayOf(0xFFFFF3E0.toInt(), 0xFFFF8F00.toInt(), 0xFFFFFAF2.toInt()),
        "cyber" to intArrayOf(0xFF0B0E14.toInt(), 0xFF00E5FF.toInt(), 0xFF0F1724.toInt())
    )

    @Volatile
    private var hostContext: Context? = null

    fun install(lp: XC_LoadPackage.LoadPackageParam) {
        val cl = lp.classLoader
        hostContext = null

        // 1) LauncherUI：状态栏 + 底栏强调色
        safeHook("com.tencent.mm.ui.LauncherUI", "onCreate", cl, Bundle::class.java) { p ->
            val act = p.thisObject as? Activity ?: return@safeHook
            hostContext = act.applicationContext
            act.window.decorView.post { applyWindowTheme(act, "launcher") }
        }

        // 2) 聊天页：背景色/图片 + 状态栏
        safeHook("com.tencent.mm.ui.chatting.ChattingUI", "onCreate", cl, Bundle::class.java) { p ->
            val act = p.thisObject as? Activity ?: return@safeHook
            act.window.decorView.postDelayed({ applyChatBackground(act); applyWindowTheme(act, "chat") }, 350)
        }

        // 3) 启动页：自定义状态栏颜色
        safeHook("com.tencent.mm.app.WeChatSplashActivity", "onCreate", cl, Bundle::class.java) { p ->
            val act = p.thisObject as? Activity ?: return@safeHook
            act.window.decorView.post { applyWindowTheme(act, "splash") }
        }

        // 4) 所有微信 Activity onResume：兜底刷新（切主题不用重启微信）
        runCatching {
            val activityCls = XposedHelpers.findClass("android.app.Activity", cl)
            XposedBridge.hookAllMethods(activityCls, "onResume", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val act = param.thisObject as? Activity ?: return
                    if (!act.javaClass.name.startsWith("com.tencent.mm.")) return
                    if (hostContext == null) hostContext = act.applicationContext
                    act.window.decorView.post { applyWindowTheme(act, "resume") }
                }
            })
        }
    }

    private fun palette(): IntArray? {
        val c = hostContext ?: return null
        if (!LocalConfig.getBool(c, LocalConfig.PREF_UI_THEME, false)) return null
        val name = LocalConfig.getString(c, LocalConfig.KEY_THEME, "default")
        return THEMES[name]?.takeIf { it[0] != 0 }
    }

    private fun accentColor(): Int? {
        val c = hostContext ?: return null
        if (!LocalConfig.getBool(c, LocalConfig.PREF_CUSTOM_ACCENT, false)) return null
        val hex = LocalConfig.getString(c, LocalConfig.KEY_ACCENT, "")
        return runCatching { Color.parseColor(hex) }.getOrNull()
    }

    private fun applyWindowTheme(act: Activity, where: String) {
        val p = palette() ?: return
        runCatching {
            val w = act.window
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
                w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                w.statusBarColor = p[0]
                val accent = accentColor() ?: p[1]
                // 亮色状态栏用深色图标
                if (isLight(p[0]) && android.os.Build.VERSION.SDK_INT >= 23) {
                    w.decorView.systemUiVisibility =
                        w.decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                }
                tintAccent(w.decorView as ViewGroup, accent, where)
            }
        }
    }

    private fun applyChatBackground(act: Activity) {
        val c = hostContext ?: return
        if (!LocalConfig.getBool(c, LocalConfig.PREF_CHAT_BG, false)) return
        val root = act.window.decorView as? ViewGroup ?: return
        val colorHex = LocalConfig.getString(c, LocalConfig.KEY_BG_COLOR, "")
        val imgPath = LocalConfig.getString(c, LocalConfig.KEY_BG_IMAGE, "")
        val drawable: Drawable? = when {
            imgPath.isNotBlank() && java.io.File(imgPath).exists() ->
                runCatching { java.io.FileInputStream(imgPath).use { Drawable.createFromStream(it, null) } }.getOrNull()
            colorHex.isNotBlank() ->
                runCatching { ColorDrawable(Color.parseColor(colorHex)) }.getOrNull()
            palette() != null -> ColorDrawable(palette()!![2])
            else -> null
        } ?: return

        // 只给聊天列表容器（ListView / RecyclerView，按类名字符串判断避免依赖）上色，
        // 不覆盖气泡与输入框。
        traverse(root) { v ->
            val cn = v.javaClass.name
            val isList = v is android.widget.ListView || cn.contains("RecyclerView")
            if (v is ViewGroup && isList) {
                val bg = v.background
                if (bg == null || (bg as? ColorDrawable)?.color == Color.TRANSPARENT) {
                    v.background = drawable
                }
            }
        }
    }

    private fun tintAccent(root: ViewGroup, color: Int, where: String) {
        if (where == "resume") return // 避免重复遍历全树
        traverse(root) { v ->
            runCatching {
                if (v is ImageView && v.tag != "nukefree_tinted") {
                    // 仅对底部 Tab 图标做着色（尺寸 40~120dp，位于屏幕下方 15%）
                    val loc = IntArray(2)
                    v.getLocationOnScreen(loc)
                    val h = v.resources.displayMetrics.heightPixels
                    if (loc[1] > h * 0.82 && v.width in 40..300 && v.height in 40..300) {
                        v.setColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN)
                        v.tag = "nukefree_tinted"
                    }
                }
            }
        }
    }

    private fun isLight(color: Int): Boolean {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        return 0.299 * r + 0.587 * g + 0.114 * b > 0.6
    }

    private fun traverse(v: View, action: (View) -> Unit) {
        action(v)
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) v.getChildAt(i)?.let { traverse(it, action) }
        }
    }

    private inline fun safeHook(
        className: String, methodName: String, cl: ClassLoader,
        vararg paramTypes: Any?, crossinline body: (XC_MethodHook.MethodHookParam) -> Unit
    ) {
        runCatching {
            val cls = XposedHelpers.findClassIfExists(className, cl) ?: return
            val m = XposedHelpers.findMethodExactIfExists(cls, methodName, *paramTypes) ?: return
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) = runCatching { body(param) }
            })
            log("ui hook ok: $className.$methodName")
        }.onFailure { log("ui hook fail $className.$methodName: ${it.message}") }
    }

    private fun log(msg: String) = runCatching { XposedBridge.log("[NukeFree-UI] $msg") }
}
