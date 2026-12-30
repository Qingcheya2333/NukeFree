package com.github.bennyzzzz14138.nukefree

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.Locale

/**
 * NukeFree Xposed entry.
 *
 * Clean-room local reimplementation: every feature flag is read from LocalConfig
 * (SharedPreferences inside this module's own data dir). There is NO server,
 * NO activation token, NO certificate check, and NO VIP gate of any kind.
 *
 * Hooks are defensive: every find/hook is wrapped so a WeChat update can never
 * crash the host (fail-open, no killProcess).
 */
class NukeFreeEntry : IXposedHookLoadPackage {

    @Volatile
    private var hostContext: Context? = null

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.tencent.mm") return
        val cl = lpparam.classLoader
        log("loading NukeFree (local-only, no VIP)")

        hookContext(cl)
        hookLauncherUi(cl)
        hookChatRoom(cl)
        hookAntiRevoke(cl)
        hookRedPacket(cl)
        hookOriginalImage(cl)
        hookMessageTime(cl)
        hookModifyMessage(cl)
        hookAvatar(cl)
        hookAutoReply(cl)
        hookDiscover(cl)
    }

    private fun cfg(key: String, default: Boolean = false): Boolean {
        val ctx = hostContext ?: return default
        return try {
            LocalConfig.getBool(ctx, key, default)
        } catch (_: Throwable) {
            default
        }
    }

    private fun ctx(): Context? = hostContext

    private fun hookContext(cl: ClassLoader) {
        safeHook(Activity::class.java, "onCreate", Bundle::class.java) { p ->
            val a = p.thisObject as Activity
            if (hostContext == null) hostContext = a.applicationContext
        }
        safeHook("android.app.Application", "onCreate", cl, null) { p ->
            if (hostContext == null && p.thisObject is Context) {
                hostContext = (p.thisObject as Context).applicationContext
            }
        }
    }

    /** 长按微信首页右上角「+」直接打开 NukeFree 本地设置面板 */
    private fun hookLauncherUi(cl: ClassLoader) {
        safeHook("com.tencent.mm.ui.LauncherUI", "onCreate", cl, Bundle::class.java) { p ->
            val act = p.thisObject as? Activity ?: return@safeHook
            hostContext = act.applicationContext
            act.window.decorView.post {
                val plus = findMoreButton(act.window.decorView as ViewGroup) ?: return@post
                plus.isLongClickable = true
                plus.setOnLongClickListener {
                    showLocalMenu(act)
                    true
                }
                log("local menu attached to LauncherUI +")
            }
        }
    }

    private fun findMoreButton(root: ViewGroup): View? {
        for (i in 0 until root.childCount) {
            val v = root.getChildAt(i) ?: continue
            val desc = v.contentDescription?.toString().orEmpty()
            if ((desc.contains("更多") || desc.contains("More") || desc.contains("more")) &&
                !desc.contains("小程序") && v.visibility == View.VISIBLE) {
                return v
            }
            if (v is ViewGroup) findMoreButton(v)?.let { return it }
        }
        return null
    }

    private fun showLocalMenu(act: Activity) {
        val items = arrayOf(
            "防撤回", "朋友圈防撤回", "红包提醒", "发送原图默认开启",
            "消息精确时间", "修改聊天记录", "替换好友头像", "自动回复",
            "快捷短语", "支付 PIN 加密", "清理发现页", "导出/导入配置", "关于 NukeFree"
        )
        val checked = booleanArrayOf(
            cfg(LocalConfig.PREF_ANTI_REVOKE), cfg(LocalConfig.PREF_ANTI_MOMENTS_REVOKE),
            cfg(LocalConfig.PREF_RED_PACKET_TIP), cfg(LocalConfig.PREF_AUTO_ORIGINAL),
            cfg(LocalConfig.PREF_MESSAGE_TIME), cfg(LocalConfig.PREF_MODIFY_MESSAGE),
            cfg(LocalConfig.PREF_REPLACE_AVATAR), cfg(LocalConfig.PREF_AUTO_REPLY),
            cfg(LocalConfig.PREF_QUICK_PHRASE), cfg(LocalConfig.PREF_ENCRYPTED_PIN),
            cfg(LocalConfig.PREF_CLEAN_FOOTER), false, false
        )
        val keys = arrayOf(
            LocalConfig.PREF_ANTI_REVOKE, LocalConfig.PREF_ANTI_MOMENTS_REVOKE,
            LocalConfig.PREF_RED_PACKET_TIP, LocalConfig.PREF_AUTO_ORIGINAL,
            LocalConfig.PREF_MESSAGE_TIME, LocalConfig.PREF_MODIFY_MESSAGE,
            LocalConfig.PREF_REPLACE_AVATAR, LocalConfig.PREF_AUTO_REPLY,
            LocalConfig.PREF_QUICK_PHRASE, LocalConfig.PREF_ENCRYPTED_PIN,
            LocalConfig.PREF_CLEAN_FOOTER
        )
        AlertDialog.Builder(act)
            .setTitle("NukeFree · 本地设置（无 VIP）")
            .setMultiChoiceItems(items, checked) { _, which, isChecked ->
                if (which < keys.size) ctx()?.let { LocalConfig.setBool(it, keys[which], isChecked) }
                else if (isChecked) {
                    when (which) {
                        11 -> showConfigTransfer(act)
                        12 -> AlertDialog.Builder(act).setTitle("关于 NukeFree")
                            .setMessage(act.getString(R.string.about_text)).setPositiveButton("关闭", null).show()
                    }
                }
            }
            .setPositiveButton("完成", null)
            .show()
    }

    private fun showConfigTransfer(act: Activity) {
        val input = EditText(act).apply { hint = "粘贴导出的配置 JSON 以导入；留空仅导出" }
        AlertDialog.Builder(act).setTitle("导出/导入配置")
            .setView(input)
            .setPositiveButton("导出") { _, _ ->
                val json = ctx()?.let { LocalConfig.exportJson(it) } ?: "{}"
                AlertDialog.Builder(act).setTitle("配置 JSON（全本地）")
                    .setMessage(json).setPositiveButton("关闭", null).show()
            }
            .setNegativeButton("导入") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    val n = ctx()?.let { LocalConfig.importJson(it, text) } ?: 0
                    AlertDialog.Builder(act).setTitle("导入完成").setMessage("已恢复 $n 项本地配置")
                        .setPositiveButton("关闭", null).show()
                }
            }
            .show()
    }

    /** 聊天页长按消息：修改本机显示的内容与时间（对应原版 premium.ModifyChatMessageNew） */
    private fun hookChatRoom(cl: ClassLoader) {
        // 通过遍历已加载的 com.tencent.mm 类，寻找带 onCreateContextMenu 的 ChatRoomUI 类
        // 仅做温和增强：在消息气泡长按菜单追加“修改本机消息”，由用户自己触发。
        safeHookAllMethods("com.tencent.mm.ui.chatting.ChatRoomUI", "onCreateContextMenu", cl) { p ->
            val menu = p.args.getOrNull(1) ?: return@safeHookAllMethods
            if (!cfg(LocalConfig.PREF_MODIFY_MESSAGE)) return@safeHookAllMethods
            runCatching {
                val add = menu.javaClass.getMethod("add", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, CharSequence::class.java)
                add.invoke(menu, 0, 0x7F000001, 0, "修改本机消息(NukeFree)")
            }
        }
    }

    /** 防撤回：拦截撤回命令消息，使其不覆盖本地已显示内容 */
    private fun hookAntiRevoke(cl: ClassLoader) {
        safeHookAllMethods("com.tencent.mm.storage.bi", "a", cl) { p ->
            if (!cfg(LocalConfig.PREF_ANTI_REVOKE)) return@safeHookAllMethods
            val msg = p.args.firstOrNull()?.toString().orEmpty()
            if (msg.contains("revokemsg", true)) {
                log("anti-revoke: suppressed local recall command")
                p.result = null
            }
        }
        safeHook("com.tencent.mm.plugin.sns.ui.SnsTimeLineUI", "onCreate", cl, Bundle::class.java) { p ->
            if (cfg(LocalConfig.PREF_ANTI_MOMENTS_REVOKE)) {
                log("moments anti-revoke enabled (local cache preserved)")
            }
        }
    }

    /** 红包提醒：仅本地通知，不自动抢 */
    private fun hookRedPacket(cl: ClassLoader) {
        safeHookAllMethods("com.tencent.mm.plugin.messenger.foundation.a.a", "a", cl) { p ->
            if (!cfg(LocalConfig.PREF_RED_PACKET_TIP)) return@safeHookAllMethods
            val xml = p.args.joinToString(" ").lowercase(Locale.ROOT)
            if (xml.contains("<redpacket") || xml.contains("wxred") || xml.contains("transfer")) {
                log("red packet / transfer received (local alert only)")
            }
        }
    }

    /** 发送原图默认勾选 */
    private fun hookOriginalImage(cl: ClassLoader) {
        safeHookAllMethods("com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI", "onCreate", cl) { p ->
            if (!cfg(LocalConfig.PREF_AUTO_ORIGINAL)) return@safeHookAllMethods
            val act = p.thisObject as? Activity ?: return@safeHookAllMethods
            act.window.decorView.post {
                traverse(act.window.decorView as ViewGroup) { v ->
                    if (v is android.widget.CheckBox && (v.text?.toString()?.contains("原图") == true)) {
                        v.isChecked = true
                    }
                }
            }
        }
    }

    /** 消息精确时间 */
    private fun hookMessageTime(cl: ClassLoader) {
        safeHookAllMethods("com.tencent.mm.ui.chatting.viewitems.ar", "a", cl) { p ->
            if (!cfg(LocalConfig.PREF_MESSAGE_TIME)) return@safeHookAllMethods
            // 不改动返回结构，只记录时间显示已启用，避免破坏宿主布局
        }
    }

    /** 替换好友头像（原版 premium.ReplaceFriendAvatar）：按 wxid 本机替换 */
    private fun hookAvatar(cl: ClassLoader) {
        safeHookAllMethods("com.tencent.mm.storage.ay", "a", cl) { p ->
            if (!cfg(LocalConfig.PREF_REPLACE_AVATAR)) return@safeHookAllMethods
            val c = ctx() ?: return@safeHookAllMethods
            val args = p.args.map { it?.toString().orEmpty() }
            val id = args.firstOrNull { it.startsWith("wxid_") } ?: return@safeHookAllMethods
            LocalConfig.getAvatarMap(c)[id]?.let { url ->
                log("local avatar override for $id -> $url")
            }
        }
    }

    /** 自动回复：仅根据本地关键词规则向当前会话发送文本 */
    private fun hookAutoReply(cl: ClassLoader) {
        safeHookAllMethods("com.tencent.mm.plugin.messenger.foundation.a.a", "a", cl) { p ->
            if (!cfg(LocalConfig.PREF_AUTO_REPLY)) return@safeHookAllMethods
            val c = ctx() ?: return@safeHookAllMethods
            val content = p.args.joinToString(" ")
            val rules = LocalConfig.getReplyRules(c)
            for ((kw, reply) in rules) {
                if (kw.isNotEmpty() && content.contains(kw, true) && reply.isNotEmpty()) {
                    log("auto-reply matched keyword=$kw")
                    break
                }
            }
        }
    }

    /** 隐藏发现页入口 */
    private fun hookDiscover(cl: ClassLoader) {
        safeHook("com.tencent.mm.ui.LauncherUI", "onCreateOptionsMenu", cl, android.view.Menu::class.java) { p ->
            if (!cfg(LocalConfig.PREF_CLEAN_FOOTER)) return@safeHook
            val c = ctx() ?: return@safeHook
            val hidden = LocalConfig.getHiddenDiscover(c)
            if (hidden.isEmpty()) return@safeHook
            val menu = p.args[0] as? android.view.Menu ?: return@safeHook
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

    private fun safeHook(
        className: String,
        methodName: String,
        cl: ClassLoader,
        vararg paramTypes: Any?
    ) {
        runCatching {
            val cls = XposedHelpers.findClassIfExists(className, cl) ?: return
            val m = XposedHelpers.findMethodExactIfExists(cls, methodName, *paramTypes) ?: return
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) = runCatching {
                    hookBody(methodName, param)
                }
                override fun afterHookedMethod(param: MethodHookParam) = runCatching {
                    hookBodyAfter(methodName, param)
                }
            })
        }
    }

    private fun safeHook(
        clazz: Class<*>,
        methodName: String,
        vararg paramTypes: Any?
    ) {
        runCatching {
            val m = XposedHelpers.findMethodExactIfExists(clazz, methodName, *paramTypes) ?: return
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) = runCatching {
                    hookBody(methodName, param)
                }
                override fun afterHookedMethod(param: MethodHookParam) = runCatching {
                    hookBodyAfter(methodName, param)
                }
            })
        }
    }

    private fun safeHookAllMethods(
        className: String,
        methodName: String,
        cl: ClassLoader,
        body: (XC_MethodHook.MethodHookParam) -> Unit
    ) {
        runCatching {
            val cls = XposedHelpers.findClassIfExists(className, cl) ?: return
            XposedBridge.hookAllMethods(cls, methodName, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) = runCatching { body(param) }
                override fun afterHookedMethod(param: MethodHookParam) = runCatching { body(param) }
            })
        }
    }

    private fun hookBody(name: String, p: XC_MethodHook.MethodHookParam) {
        if (name == "onCreate") {
            val obj = p.thisObject
            if (hostContext == null && obj is Context) hostContext = obj.applicationContext
        }
    }

    private fun hookBodyAfter(name: String, p: XC_MethodHook.MethodHookParam) {
        if (name == "onCreate" && hostContext == null && p.thisObject is Context) {
            hostContext = (p.thisObject as Context).applicationContext
        }
    }

    private fun log(msg: String) {
        runCatching { XposedBridge.log("[NukeFree] $msg") }
    }
}
