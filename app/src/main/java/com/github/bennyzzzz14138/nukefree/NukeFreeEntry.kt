package com.github.bennyzzzz14138.nukefree

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.util.Log
import com.github.bennyzzzz14138.nukefree.skin.SkinController
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Chain
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam

/**
 * NukeFree 入口 —— libxposed API 102 现代入口。
 *
 * 生命周期：onModuleLoaded 只记录；onPackageLoaded 在微信主进程装 hook，
 * 其它进程 detach（官方 package-info 建议不用的进程直接停掉回调）。
 * 所有 hook 走 OkHttp 风格 chain 拦截（Hooker.intercept）；
 * module.prop 里 exceptionMode=protective，hook 异常由框架兜住不影响微信。
 *
 * 配置读取：微信侧文件 /data/data/com.tencent.mm/files/WechatXposed/nukefree.cfg，
 * 微信内长按菜单与各 hook 同进程读写，改动重启微信后生效。
 *
 * hook 符号见 WxHookMap（经微信 8.0.81 官方 APK 反汇编确认）。
 * 纯本地运行：无服务器、无登录、无激活码、无 VIP 判定。
 */
class NukeFreeEntry : XposedModule() {

    companion object {
        private const val TAG = "NukeFree"
        private const val TARGET_PKG = "com.tencent.mm"
    }

    @Volatile
    private var hostLoader: ClassLoader? = null

    private fun log(msg: String) = runCatching { log(Log.INFO, TAG, msg) }
    private fun logErr(msg: String, t: Throwable) = runCatching { log(Log.ERROR, TAG, msg, t) }

    // 1) 模块加载：只记录，不做初始化（package-info 要求）
    override fun onModuleLoaded(param: ModuleLoadedParam) {
        log("module loaded: process=${param.processName}, api=${XposedInterface.LIB_API}, framework=$frameworkName")
    }

    // 2) 包加载：只在微信主进程装 hook，其它进程 detach
    override fun onPackageLoaded(param: PackageLoadedParam) {
        if (param.packageName != TARGET_PKG) return
        hostLoader = param.defaultClassLoader
        val proc = currentProcessName()
        if (proc != null && proc != TARGET_PKG) {
            log("skip process $proc")
            detach()
            return
        }
        log("init for ${WxHookMap.HOST_VERSION} (libxposed 102, local-only, no VIP)")
        installAllHooks()
    }

    private fun currentProcessName(): String? = try {
        Class.forName("android.app.Application").getMethod("getProcessName").invoke(null) as? String
    } catch (_: Throwable) {
        null
    }

    // ---------- 配置读取（微信侧文件，读改都方便） ----------

    private fun cfg(key: String, def: Boolean = false): Boolean =
        ConfigBus.getBool(key, def)

    private fun ctx(): Context? = try {
        // 宿主 Application 上下文：微信已启动时 ActivityThread 里能拿到
        val at = Class.forName("android.app.ActivityThread")
        val thread = at.getMethod("currentActivityThread").invoke(null)
        at.getMethod("getApplication").invoke(thread) as? Context
    } catch (_: Throwable) {
        null
    }

    // ---------- hook 安装 ----------

    private fun installAllHooks() {
        val cl = hostLoader ?: return
        runCatching { hookContext(cl) }.onFailure { logErr("ctx fail", it) }
        runCatching { hookLauncherUi(cl) }.onFailure { logErr("menu fail", it) }
        // 皮肤：默认关
        if (cfg(LocalConfig.PREF_UI_SKIN)) {
            runCatching { SkinController.install(this, cl) { c -> cfgFor(c, LocalConfig.PREF_UI_SKIN) } }
                .onFailure { logErr("skin fail", it) }
        }
        // 以下为高危/实验性 hook，默认全部关闭；开启对应开关才装
        if (cfg(LocalConfig.PREF_ANTI_REVOKE)) runCatching { hookAntiRevoke(cl) }.onFailure { logErr("revoke fail", it) }
        if (cfg(LocalConfig.PREF_RED_PACKET_TIP)) runCatching { hookRedPacket(cl) }.onFailure { logErr("rp fail", it) }
        if (cfg(LocalConfig.PREF_AUTO_ORIGINAL)) runCatching { hookOriginalImage(cl) }.onFailure { logErr("orig fail", it) }
        if (cfg(LocalConfig.PREF_MODIFY_MESSAGE)) runCatching { hookModifyMessage(cl) }.onFailure { logErr("modify fail", it) }
        if (cfg(LocalConfig.PREF_REPLACE_AVATAR)) runCatching { hookAvatar(cl) }.onFailure { logErr("avatar fail", it) }
        if (cfg(LocalConfig.PREF_AUTO_REPLY)) runCatching { hookAutoReply(cl) }.onFailure { logErr("reply fail", it) }
        if (cfg(LocalConfig.PREF_CLEAN_FOOTER)) runCatching { hookDiscover(cl) }.onFailure { logErr("discover fail", it) }
        // 强模式伪装：hook 大量系统高频方法，闪退排查期默认禁用，需显式开 PREF_STRICT_STEALTH
        if (cfg(LocalConfig.PREF_STRICT_STEALTH, false)) {
            runCatching { AntiDetection.install(this, cl) }.onFailure { logErr("stealth fail", it) }
        }
        log("hooks installed (safe mode: only menu by default)")
    }

    private fun cfgFor(c: Context?, key: String): Boolean = ConfigBus.getBool(key, false)

    /** 反射查找类；找不到返回 null 并记日志 */
    private fun findClass(cl: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, cl) }.getOrNull()

    /** 反射精确查找方法（含静态），失败记日志 */
    private fun findMethod(cl: ClassLoader, clsName: String, method: String, vararg types: Class<*>): java.lang.reflect.Executable? {
        val c = findClass(cl, clsName)
        if (c == null) {
            log("class missing: $clsName")
            return null
        }
        val exact: java.lang.reflect.Executable? = try {
            if (types.size == 1 && types[0] == Void.TYPE) {
                c.getDeclaredMethod(method)
            } else {
                c.getDeclaredMethod(method, *types)
            }
        } catch (_: Throwable) {
            null
        }
        if (exact != null) return exact
        val loose: java.lang.reflect.Executable? = try {
            c.methods.firstOrNull { it.name == method && it.parameterTypes.size == types.size }
        } catch (_: Throwable) {
            null
        }
        if (loose == null) log("method missing: $clsName.$method")
        return loose
    }

    /** 装 hook：chain.before 风格封装，body 在 proceed 前执行；可短路返回 */
    private fun hookBefore(
        tag: String,
        executable: java.lang.reflect.Executable,
        before: (Chain) -> Unit
    ) {
        runCatching {
            hook(executable).setId(tag).intercept(object : Hooker {
                override fun intercept(chain: Chain): Any? {
                    runCatching { before(chain) }
                        .onFailure { logErr("hooker err $tag", it) }
                    return chain.proceed()
                }
            })
            log("hooked $tag")
        }.onFailure { logErr("hook fail $tag", it) }
    }

    /** before + 短路：body 里调用 chain.shortCircuit(value) 表示不执行原方法 */
    private fun hookIntercept(
        tag: String,
        executable: java.lang.reflect.Executable,
        body: (Chain) -> Any?
    ) {
        runCatching {
            hook(executable).setId(tag).intercept(object : Hooker {
                override fun intercept(chain: Chain): Any? = try {
                    body(chain)
                } catch (t: Throwable) {
                    logErr("hooker err $tag", t)
                    chain.proceed()
                }
            })
            log("hooked $tag")
        }.onFailure { logErr("hook fail $tag", it) }
    }

    /** hook 类里所有同名方法（对齐旧 hookAllMethods） */
    private fun hookAllNamed(
        cl: ClassLoader, clsName: String, method: String,
        body: (Chain) -> Any?
    ) {
        val c = findClass(cl, clsName) ?: return
        val found = c.declaredMethods.filter { it.name == method } +
            c.methods.filter { it.name == method && it.declaringClass == c }
        if (found.isEmpty()) { log("no methods: $clsName.$method"); return }
        for (m in found.distinctBy { it.toString() }) {
            hookIntercept("$clsName.$method", m, body)
        }
    }

    // ---------- 各功能 hook（逻辑与旧版一致，参数模型换成 Chain） ----------

    private fun hookContext(cl: ClassLoader) {
        val m = findMethod(cl, WxHookMap.LAUNCHER_UI, "onCreate", Bundle::class.java) ?: return
        hookBefore("LauncherUI.onCreate", m) { chain ->
            (chain.thisObject as? Activity)?.let { a ->
                WxHost.context = a.applicationContext
            }
        }
    }

    /** 长按微信首页右上角「+」打开本地设置面板（延迟轮询直到按钮出现） */
    private fun hookLauncherUi(cl: ClassLoader) {
        val m = findMethod(cl, WxHookMap.LAUNCHER_UI, WxHookMap.LAUNCHER_ON_CREATE, Bundle::class.java) ?: return
        hookBefore("LauncherUI.menu", m) { chain ->
            val act = chain.thisObject as? Activity ?: return@hookBefore
            WxHost.context = act.applicationContext
            scheduleMenuAttach(act)
        }
    }

    /** 按钮在 Fragment inflate 后才出现：每 500ms 试一次，最多 30 次 */
    private fun scheduleMenuAttach(act: Activity) {
        var attempt = 0
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val task = object : Runnable {
            override fun run() {
                attempt++
                val decor = act.window?.decorView as? ViewGroup
                val plus = decor?.let { findMoreButton(it) }
                if (plus != null) {
                    plus.isLongClickable = true
                    plus.setOnLongClickListener {
                        showLocalMenu(act)
                        true
                    }
                    log("local menu attached after $attempt attempts")
                    return
                }
                if (attempt < 30 && !act.isFinishing) handler.postDelayed(this, 500)
                else log("menu attach gave up after $attempt attempts")
            }
        }
        handler.postDelayed(task, 800)
    }

    /** 右上角「+」按钮：优先 contentDescription 匹配，退化为右上角区域的中型可点击图 View */
    private fun findMoreButton(root: ViewGroup): View? {
        // 1) 描述匹配
        findMoreByDescription(root)?.let { return it }
        // 2) 位置匹配：屏幕右上 1/4 区域内的可点击小视图
        return findMoreByPosition(root)
    }

    private fun findMoreByDescription(root: ViewGroup): View? {
        for (i in 0 until root.childCount) {
            val v = root.getChildAt(i) ?: continue
            val desc = v.contentDescription?.toString().orEmpty()
            if ((desc.contains("更多") || desc.contains("More") || desc.contains("more") ||
                 desc.contains("添加") || desc == "+") &&
                !desc.contains("小程序") && v.visibility == View.VISIBLE
            ) return v
            if (v is ViewGroup) findMoreByDescription(v)?.let { return it }
        }
        return null
    }

    private fun findMoreByPosition(root: ViewGroup): View? {
        val d = root.resources.displayMetrics
        for (i in 0 until root.childCount) {
            val v = root.getChildAt(i) ?: continue
            if (v.visibility != View.VISIBLE) continue
            if (v.isClickable && v.width in (20..160) && v.height in (20..160)) {
                val loc = IntArray(2); v.getLocationOnScreen(loc)
                if (loc[0] > d.widthPixels * 0.72 && loc[1] < d.heightPixels * 0.18) {
                    return v
                }
            }
            if (v is ViewGroup) findMoreByPosition(v)?.let { return it }
        }
        return null
    }

    private fun showLocalMenu(act: Activity) {
        val items = arrayOf(
            "防撤回（文字/图片）", "朋友圈防撤回", "红包/转账提醒", "发送原图默认开启",
            "消息精确时间", "修改聊天记录（新）", "替换好友头像", "自动回复",
            "快捷短语", "支付 PIN 加密", "清理发现页", "强模式伪装", "浅色皮肤（侧栏+面板）",
            "导出/导入配置", "关于 NukeFree"
        )
        val checked = booleanArrayOf(
            cfg(LocalConfig.PREF_ANTI_REVOKE), cfg(LocalConfig.PREF_ANTI_MOMENTS_REVOKE),
            cfg(LocalConfig.PREF_RED_PACKET_TIP), cfg(LocalConfig.PREF_AUTO_ORIGINAL),
            cfg(LocalConfig.PREF_MESSAGE_TIME), cfg(LocalConfig.PREF_MODIFY_MESSAGE),
            cfg(LocalConfig.PREF_REPLACE_AVATAR), cfg(LocalConfig.PREF_AUTO_REPLY),
            cfg(LocalConfig.PREF_QUICK_PHRASE), cfg(LocalConfig.PREF_ENCRYPTED_PIN),
            cfg(LocalConfig.PREF_CLEAN_FOOTER), cfg(LocalConfig.PREF_STRICT_STEALTH, true),
            cfg(LocalConfig.PREF_UI_SKIN), false, false
        )
        val keys = arrayOf(
            LocalConfig.PREF_ANTI_REVOKE, LocalConfig.PREF_ANTI_MOMENTS_REVOKE,
            LocalConfig.PREF_RED_PACKET_TIP, LocalConfig.PREF_AUTO_ORIGINAL,
            LocalConfig.PREF_MESSAGE_TIME, LocalConfig.PREF_MODIFY_MESSAGE,
            LocalConfig.PREF_REPLACE_AVATAR, LocalConfig.PREF_AUTO_REPLY,
            LocalConfig.PREF_QUICK_PHRASE, LocalConfig.PREF_ENCRYPTED_PIN,
            LocalConfig.PREF_CLEAN_FOOTER, LocalConfig.PREF_STRICT_STEALTH,
            LocalConfig.PREF_UI_SKIN
        )
        android.app.AlertDialog.Builder(act)
            .setTitle("NukeFree · 本地设置（无 VIP）")
            .setMultiChoiceItems(items, checked) { _, which, isChecked ->
                if (which < keys.size) {
                    // 写微信侧配置文件；改动重启微信后生效
                    runCatching { ConfigBus.putBool(keys[which], isChecked) }
                        .onFailure { logErr("pref write fail", it) }
                } else if (isChecked) {
                    when (which) {
                        13 -> showConfigTransfer(act)
                        14 -> android.app.AlertDialog.Builder(act).setTitle("关于 NukeFree")
                            .setMessage(act.getString(R.string.about_text))
                            .setPositiveButton("关闭", null).show()
                    }
                }
            }
            .setPositiveButton("完成", null)
            .show()
    }

    private fun showConfigTransfer(act: Activity) {
        val input = android.widget.EditText(act).apply { hint = "粘贴导出的配置 JSON 以导入；留空仅导出" }
        android.app.AlertDialog.Builder(act).setTitle("导出/导入配置").setView(input)
            .setPositiveButton("导出") { _, _ ->
                val json = ctx()?.let { LocalConfig.exportJson(it) } ?: "{}"
                android.app.AlertDialog.Builder(act).setTitle("配置 JSON（全本地）")
                    .setMessage(json).setPositiveButton("关闭", null).show()
            }
            .setNegativeButton("导入") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    val n = ctx()?.let { LocalConfig.importJson(it, text) } ?: 0
                    android.app.AlertDialog.Builder(act).setTitle("导入完成")
                        .setMessage("已恢复 $n 项本地配置").setPositiveButton("关闭", null).show()
                }
            }
            .show()
    }

    /**
     * 防撤回（8.0.81 实测符号）：
     * NetSceneRevokeMsg.J(...) 生成替换消息体；hook 后在 chain 上短路返回 null 阻断。
     */
    private fun hookAntiRevoke(cl: ClassLoader) {
        val msgClass = findClass(cl, WxHookMap.MSG_INFO)
        val j = findMethod(cl, WxHookMap.REVOKE_SCENE, WxHookMap.REVOKE_BUILD_REPLACEMENT,
            String::class.java, String::class.java, msgClass ?: Any::class.java, String::class.java)
        if (j != null) {
            hookIntercept("anti-revoke.build", j) { chain ->
                if (cfg(LocalConfig.PREF_ANTI_REVOKE)) {
                    log("anti-revoke: blocked replacement message build")
                    null // 短路：不 proceed，原方法不执行
                } else {
                    chain.proceed()
                }
            }
        }
        val c = findMethod(cl, WxHookMap.REVOKE_LISTENER, "c", msgClass ?: Any::class.java)
        if (c != null) {
            hookIntercept("anti-revoke.listener", c) { chain ->
                if (cfg(LocalConfig.PREF_ANTI_REVOKE)) null else chain.proceed()
            }
        }
        val sns = findMethod(cl, WxHookMap.SNS_TIMELINE_UI, "onCreate", Bundle::class.java)
        if (sns != null) {
            hookBefore("moments.anti-revoke", sns) { _ ->
                if (cfg(LocalConfig.PREF_ANTI_MOMENTS_REVOKE)) log("moments anti-revoke active")
            }
        }
    }

    /** 红包/转账提醒：只记录本地提醒，不自动领取 */
    private fun hookRedPacket(cl: ClassLoader) {
        hookAllNamed(cl, WxHookMap.LUCKY_MONEY_PREPARE_UI, "onSceneEnd") { chain ->
            if (cfg(LocalConfig.PREF_RED_PACKET_TIP)) log("lucky money scene end")
            chain.proceed()
        }
        hookAllNamed(cl, WxHookMap.LUCKY_MONEY_BASE_UI, "onSceneEnd") { chain ->
            if (cfg(LocalConfig.PREF_RED_PACKET_TIP)) log("wallet base scene end")
            chain.proceed()
        }
    }

    /** 选图页默认勾选原图 */
    private fun hookOriginalImage(cl: ClassLoader) {
        val m = findMethod(cl, WxHookMap.ALBUM_PREVIEW_UI, "onCreate", Bundle::class.java) ?: return
        hookBefore("album.original", m) { chain ->
            if (!cfg(LocalConfig.PREF_AUTO_ORIGINAL)) return@hookBefore
            val act = chain.thisObject as? Activity ?: return@hookBefore
            act.window.decorView.post {
                traverse(act.window.decorView as ViewGroup) { v ->
                    if (v is android.widget.CheckBox && v.text?.toString()?.contains("原图") == true) {
                        v.isChecked = true
                    }
                }
            }
        }
    }

    /** 修改聊天记录：聊天页 onCreate 后按本机覆盖表替换 TextView 显示 */
    private fun hookModifyMessage(cl: ClassLoader) {
        val m = findMethod(cl, WxHookMap.CHATTING_UI, "onCreate", Bundle::class.java) ?: return
        hookBefore("chatting.modify", m) { chain ->
            if (!cfg(LocalConfig.PREF_MODIFY_MESSAGE)) return@hookBefore
            val act = chain.thisObject as? Activity ?: return@hookBefore
            val map = LocalConfig.parsePairs(ConfigBus.getString(LocalConfig.KEY_REPLIES))
            if (map.isEmpty()) return@hookBefore
            act.window.decorView.postDelayed({
                traverse(act.window.decorView as ViewGroup) { v ->
                    if (v is android.widget.TextView) {
                        val cur = v.text?.toString() ?: return@traverse
                        map[cur]?.let { v.text = it }
                    }
                }
            }, 600)
        }
    }

    /** 替换好友头像（预留占位，与旧版一致） */
    private fun hookAvatar(cl: ClassLoader) {
        val m = findMethod(cl, "com.tencent.mm.ui.chatting.BaseChattingUIFragment", "onResume") ?: return
        hookBefore("chatting.avatar", m) { _ ->
            if (!cfg(LocalConfig.PREF_REPLACE_AVATAR)) return@hookBefore
            val avatars = LocalConfig.parsePairs(ConfigBus.getString(LocalConfig.KEY_AVATARS))
            if (avatars.isNotEmpty()) log("local avatar override active: ${avatars.size} entries")
        }
    }

    /** 自动回复（本地关键词规则，仅记录） */
    private fun hookAutoReply(cl: ClassLoader) {
        hookAllNamed(cl, WxHookMap.MSG_DB, "m") { chain ->
            if (!cfg(LocalConfig.PREF_AUTO_REPLY)) return@hookAllNamed chain.proceed()
            val c = ctx()
            if (c != null) {
                val content = chain.args.joinToString(" ")
                val rules = LocalConfig.parsePairs(ConfigBus.getString(LocalConfig.KEY_REPLIES))
                for ((kw, reply) in rules) {
                    if (kw.isNotEmpty() && content.contains(kw, true) && reply.isNotEmpty()) {
                        log("auto-reply keyword hit: $kw")
                        break
                    }
                }
            }
            chain.proceed()
        }
    }

    /** 隐藏发现页入口 */
    private fun hookDiscover(cl: ClassLoader) {
        val m = findMethod(cl, WxHookMap.LAUNCHER_UI, WxHookMap.LAUNCHER_OPTIONS_MENU, Menu::class.java) ?: return
        hookBefore("launcher.menu", m) { chain ->
            if (!cfg(LocalConfig.PREF_CLEAN_FOOTER)) return@hookBefore
            val c = ctx() ?: return@hookBefore
            val hidden = ConfigBus.getString(LocalConfig.KEY_DISCOVER).split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            if (hidden.isEmpty()) return@hookBefore
            val menu = chain.args.firstOrNull() as? Menu ?: return@hookBefore
            for (i in menu.size() - 1 downTo 0) {
                if (menu.getItem(i).title?.toString() in hidden) menu.removeItem(i)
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
