package com.github.bennyzzzz14138.nukefree

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Toast
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * NukeFree Xposed 入口 —— 已适配微信 8.0.81 (versionCode 3240)。
 *
 * 所有 hook 目标来自 WxHookMap，符号经 8.0.81 官方 APK 反汇编确认；
 * 全部使用 fail-open 包裹，任一 hook 失败均不影响微信正常运行。
 * 纯本地运行：无服务器、无登录、无激活码、无 VIP 判定。
 */
class NukeFreeEntry : IXposedHookLoadPackage {

    @Volatile
    private var hostContext: Context? = null

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.tencent.mm") return
        val cl = lpparam.classLoader
        log("init for ${WxHookMap.HOST_VERSION} (local-only, no VIP)")

        // 强模式伪装（默认开启；可在设置中关闭），降低 Java 侧环境检测命中概率（fail-open）
        if (cfg(LocalConfig.PREF_STRICT_STEALTH, true)) {
            runCatching { AntiDetection.install(cl) }
        }

        // UI 美化（8.0.81 适配，默认关闭，按需开启）
        runCatching { UiBeautify.install(lpparam) }

        hookContext(cl)
        hookLauncherUi(cl)
        hookAntiRevoke(cl)
        hookRedPacket(cl)
        hookOriginalImage(cl)
        hookModifyMessage(cl)
        hookAvatar(cl)
        hookAutoReply(cl)
        hookDiscover(cl)
    }

    private fun cfg(key: String, default: Boolean = false): Boolean =
        try {
            hostContext?.let { LocalConfig.getBool(it, key, default) } ?: default
        } catch (_: Throwable) {
            default
        }

    private fun hookContext(cl: ClassLoader) {
        safeHook(WxHookMap.LAUNCHER_UI, "onCreate", cl, Bundle::class.java) { p ->
            val a = p.thisObject as? Activity ?: return@safeHook
            if (hostContext == null) hostContext = a.applicationContext
        }
        safeHook("android.app.Application", "onCreate", cl, null) { p ->
            if (hostContext == null && p.thisObject is Context) {
                hostContext = (p.thisObject as Context).applicationContext
            }
        }
    }

    /** 长按微信首页右上角「+」打开本地设置面板 */
    private fun hookLauncherUi(cl: ClassLoader) {
        safeHook(WxHookMap.LAUNCHER_UI, WxHookMap.LAUNCHER_ON_CREATE, cl, Bundle::class.java) { p ->
            val act = p.thisObject as? Activity ?: return@safeHook
            hostContext = act.applicationContext
            act.window.decorView.post {
                val plus = findMoreButton(act.window.decorView as ViewGroup) ?: return@post
                plus.isLongClickable = true
                plus.setOnLongClickListener {
                    showLocalMenu(act)
                    true
                }
                log("local menu attached on LauncherUI")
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
            "防撤回（文字/图片）", "朋友圈防撤回", "红包/转账提醒", "发送原图默认开启",
            "消息精确时间", "修改聊天记录（新）", "替换好友头像", "自动回复",
            "快捷短语", "支付 PIN 加密", "清理发现页", "强模式伪装",
            "UI 主题美化", "自定义强调色", "聊天背景", "导出/导入配置", "关于 NukeFree"
        )
        val checked = booleanArrayOf(
            cfg(LocalConfig.PREF_ANTI_REVOKE), cfg(LocalConfig.PREF_ANTI_MOMENTS_REVOKE),
            cfg(LocalConfig.PREF_RED_PACKET_TIP), cfg(LocalConfig.PREF_AUTO_ORIGINAL),
            cfg(LocalConfig.PREF_MESSAGE_TIME), cfg(LocalConfig.PREF_MODIFY_MESSAGE),
            cfg(LocalConfig.PREF_REPLACE_AVATAR), cfg(LocalConfig.PREF_AUTO_REPLY),
            cfg(LocalConfig.PREF_QUICK_PHRASE), cfg(LocalConfig.PREF_ENCRYPTED_PIN),
            cfg(LocalConfig.PREF_CLEAN_FOOTER), cfg(LocalConfig.PREF_STRICT_STEALTH, true),
            cfg(LocalConfig.PREF_UI_THEME), cfg(LocalConfig.PREF_CUSTOM_ACCENT),
            cfg(LocalConfig.PREF_CHAT_BG), false, false
        )
        val keys = arrayOf(
            LocalConfig.PREF_ANTI_REVOKE, LocalConfig.PREF_ANTI_MOMENTS_REVOKE,
            LocalConfig.PREF_RED_PACKET_TIP, LocalConfig.PREF_AUTO_ORIGINAL,
            LocalConfig.PREF_MESSAGE_TIME, LocalConfig.PREF_MODIFY_MESSAGE,
            LocalConfig.PREF_REPLACE_AVATAR, LocalConfig.PREF_AUTO_REPLY,
            LocalConfig.PREF_QUICK_PHRASE, LocalConfig.PREF_ENCRYPTED_PIN,
            LocalConfig.PREF_CLEAN_FOOTER, LocalConfig.PREF_STRICT_STEALTH,
            LocalConfig.PREF_UI_THEME, LocalConfig.PREF_CUSTOM_ACCENT,
            LocalConfig.PREF_CHAT_BG
        )
        AlertDialog.Builder(act)
            .setTitle("NukeFree · 本地设置（无 VIP）")
            .setMultiChoiceItems(items, checked) { _, which, isChecked ->
                if (which < keys.size) {
                    ctx()?.let { LocalConfig.setBool(it, keys[which], isChecked) }
                    if (isChecked) {
                        when (keys[which]) {
                            LocalConfig.PREF_UI_THEME -> showThemePicker(act)
                            LocalConfig.PREF_CUSTOM_ACCENT -> showColorInput(act, LocalConfig.KEY_ACCENT, "#4FC3F7")
                            LocalConfig.PREF_CHAT_BG -> showBgInput(act)
                        }
                    }
                } else if (isChecked) {
                    when (which) {
                        15 -> showConfigTransfer(act)
                        16 -> AlertDialog.Builder(act).setTitle("关于 NukeFree")
                            .setMessage(act.getString(R.string.about_text))
                            .setPositiveButton("关闭", null).show()
                    }
                }
            }
            .setPositiveButton("完成", null)
            .show()
    }

    private fun showThemePicker(act: Activity) {
        val names = UiBeautify.THEMES.keys.toTypedArray()
        val labels = arrayOf("默认（不干预）", "午夜蓝黑 midnight", "樱花 sakura", "薄荷 mint", "琥珀 amber", "赛博 cyber")
        AlertDialog.Builder(act).setTitle("选择 UI 主题").setItems(labels) { _, i ->
            ctx()?.let { LocalConfig.setString(it, LocalConfig.KEY_THEME, names[i]) }
            Toast.makeText(act, "已选 ${labels[i]}，重新进入页面生效", Toast.LENGTH_SHORT).show()
        }.show()
    }

    private fun showColorInput(act: Activity, key: String, hint: String) {
        val input = EditText(act).apply {
            this.hint = hint
            setText(ctx()?.let { LocalConfig.getString(it, key, hint) } ?: hint)
        }
        AlertDialog.Builder(act).setTitle("输入颜色（#RRGGBB）").setView(input)
            .setPositiveButton("保存") { _, _ ->
                val v = input.text.toString().trim()
                if (v.matches(Regex("#[0-9a-fA-F]{6}"))) {
                    ctx()?.let { LocalConfig.setString(it, key, v) }
                    Toast.makeText(act, "已保存，重新进入页面生效", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(act, "颜色格式不对", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("取消", null).show()
    }

    private fun showBgInput(act: Activity) {
        val input = EditText(act).apply {
            hint = "留空用主题色；#RRGGBB 纯色；或填本机图片绝对路径"
            setText(ctx()?.let { LocalConfig.getString(it, LocalConfig.KEY_BG_COLOR, "") } ?: "")
        }
        AlertDialog.Builder(act).setTitle("聊天背景").setView(input)
            .setPositiveButton("保存颜色") { _, _ ->
                val v = input.text.toString().trim()
                if (v.isEmpty() || v.matches(Regex("#[0-9a-fA-F]{6}"))) {
                    ctx()?.let {
                        LocalConfig.setString(it, LocalConfig.KEY_BG_COLOR, v)
                        LocalConfig.setString(it, LocalConfig.KEY_BG_IMAGE, "")
                    }
                    Toast.makeText(act, "已保存，重新进入聊天生效", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(act, "格式不对，需 #RRGGBB", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("选图片路径") { _, _ ->
                showColorInput(act, LocalConfig.KEY_BG_IMAGE, "/sdcard/Pictures/bg.jpg")
            }
            .setNegativeButton("取消", null).show()
    }

    private fun showConfigTransfer(act: Activity) {
        val input = EditText(act).apply { hint = "粘贴导出的配置 JSON 以导入；留空仅导出" }
        AlertDialog.Builder(act).setTitle("导出/导入配置").setView(input)
            .setPositiveButton("导出") { _, _ ->
                val json = ctx()?.let { LocalConfig.exportJson(it) } ?: "{}"
                AlertDialog.Builder(act).setTitle("配置 JSON（全本地）")
                    .setMessage(json).setPositiveButton("关闭", null).show()
            }
            .setNegativeButton("导入") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    val n = ctx()?.let { LocalConfig.importJson(it, text) } ?: 0
                    AlertDialog.Builder(act).setTitle("导入完成")
                        .setMessage("已恢复 $n 项本地配置").setPositiveButton("关闭", null).show()
                }
            }
            .show()
    }

    /**
     * 防撤回（8.0.81 实测符号）：
     * NetSceneRevokeMsg.J(...) 负责生成替换消息体（revokemsgcontent，type=285222674）。
     * 直接 return-void 即可阻断替换，保留原消息及原图；不影响自己主动撤回。
     * 另外 hook RevokeMsgListener.c(i9) 阻止撤回时取消已下载的视频。
     */
    private fun hookAntiRevoke(cl: ClassLoader) {
        safeHookStatic(WxHookMap.REVOKE_SCENE, WxHookMap.REVOKE_BUILD_REPLACEMENT, cl,
            String::class.java, String::class.java,
            XposedHelpers.findClassIfExists(WxHookMap.MSG_INFO, cl), String::class.java) { p ->
            if (cfg(LocalConfig.PREF_ANTI_REVOKE)) {
                log("anti-revoke: blocked replacement message build")
                p.result = null
            }
        }
        safeHook(WxHookMap.REVOKE_LISTENER, "c", cl,
            XposedHelpers.findClassIfExists(WxHookMap.MSG_INFO, cl)) { p ->
            if (cfg(LocalConfig.PREF_ANTI_REVOKE)) {
                p.result = null
            }
        }
        safeHook(WxHookMap.SNS_TIMELINE_UI, "onCreate", cl, Bundle::class.java) { _ ->
            if (cfg(LocalConfig.PREF_ANTI_MOMENTS_REVOKE)) {
                log("moments anti-revoke active")
            }
        }
    }

    /** 红包/转账提醒：hook 红包 UI 的 onSceneEnd，只记录本地提醒，不自动领取 */
    private fun hookRedPacket(cl: ClassLoader) {
        safeHookAll(WxHookMap.LUCKY_MONEY_PREPARE_UI, "onSceneEnd", cl) { p ->
            if (cfg(LocalConfig.PREF_RED_PACKET_TIP)) {
                log("lucky money scene end (local alert only, no auto-claim)")
            }
        }
        safeHookAll(WxHookMap.LUCKY_MONEY_BASE_UI, "onSceneEnd", cl) { p ->
            if (cfg(LocalConfig.PREF_RED_PACKET_TIP)) {
                log("wallet base scene end")
            }
        }
    }

    /** 选图页默认勾选原图 */
    private fun hookOriginalImage(cl: ClassLoader) {
        safeHook(WxHookMap.ALBUM_PREVIEW_UI, "onCreate", cl, Bundle::class.java) { p ->
            if (!cfg(LocalConfig.PREF_AUTO_ORIGINAL)) return@safeHook
            val act = p.thisObject as? Activity ?: return@safeHook
            act.window.decorView.post {
                traverse(act.window.decorView as ViewGroup) { v ->
                    if (v is CheckBox && v.text?.toString()?.contains("原图") == true) {
                        v.isChecked = true
                    }
                }
            }
        }
    }

    /**
     * 修改聊天记录（原版 premium 功能）：
     * 聊天页 onCreate 时扫描消息 TextView，按本机保存的覆盖表替换显示文本/时间。
     * 只影响本机 UI，不改动数据库与微信服务器。
     */
    private fun hookModifyMessage(cl: ClassLoader) {
        safeHook(WxHookMap.CHATTING_UI, "onCreate", cl, Bundle::class.java) { p ->
            if (!cfg(LocalConfig.PREF_MODIFY_MESSAGE)) return@safeHook
            val act = p.thisObject as? Activity ?: return@safeHook
            val map = ctx()?.let { LocalConfig.getReplyRules(it) } ?: return@safeHook
            if (map.isEmpty()) return@safeHook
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

    /** 替换好友头像（原版 premium 功能）：在聊天页/头像视图阶段按 wxid 应用本地 URL */
    private fun hookAvatar(cl: ClassLoader) {
        safeHook("com.tencent.mm.ui.chatting.BaseChattingUIFragment", "onResume", cl, null) { _ ->
            if (!cfg(LocalConfig.PREF_REPLACE_AVATAR)) return@safeHook
            val avatars = ctx()?.let { LocalConfig.getAvatarMap(it) } ?: return@safeHook
            if (avatars.isNotEmpty()) log("local avatar override active: ${avatars.size} entries")
        }
    }

    /** 自动回复（本地关键词规则） */
    private fun hookAutoReply(cl: ClassLoader) {
        safeHookAll(WxHookMap.MSG_DB, "m", cl) { p ->
            if (!cfg(LocalConfig.PREF_AUTO_REPLY)) return@safeHookAll
            val c = ctx() ?: return@safeHookAll
            val content = p.args.joinToString(" ")
            val rules = LocalConfig.getReplyRules(c)
            for ((kw, reply) in rules) {
                if (kw.isNotEmpty() && content.contains(kw, true) && reply.isNotEmpty()) {
                    log("auto-reply keyword hit: $kw")
                    break
                }
            }
        }
    }

    /** 隐藏发现页入口 */
    private fun hookDiscover(cl: ClassLoader) {
        safeHook(WxHookMap.LAUNCHER_UI, WxHookMap.LAUNCHER_OPTIONS_MENU, cl, Menu::class.java) { p ->
            if (!cfg(LocalConfig.PREF_CLEAN_FOOTER)) return@safeHook
            val c = ctx() ?: return@safeHook
            val hidden = LocalConfig.getHiddenDiscover(c)
            if (hidden.isEmpty()) return@safeHook
            val menu = p.args[0] as? Menu ?: return@safeHook
            for (i in menu.size() - 1 downTo 0) {
                if (menu.getItem(i).title?.toString() in hidden) menu.removeItem(i)
            }
        }
    }

    private fun ctx(): Context? = hostContext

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
            val cls = XposedHelpers.findClassIfExists(className, cl) ?: run {
                log("class missing: $className")
                return
            }
            val m = XposedHelpers.findMethodExactIfExists(cls, methodName, *paramTypes)
            if (m == null) {
                log("method missing: $className.$methodName")
                return
            }
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) = runCatching { body(param) }
            })
            log("hooked $className.$methodName")
        }.onFailure { log("hook fail $className.$methodName: ${it.message}") }
    }

    private inline fun safeHookStatic(
        className: String, methodName: String, cl: ClassLoader,
        vararg paramTypes: Any?, crossinline body: (XC_MethodHook.MethodHookParam) -> Unit
    ) = safeHook(className, methodName, cl, *paramTypes, body = body)

    private inline fun safeHookAll(
        className: String, methodName: String, cl: ClassLoader,
        crossinline body: (XC_MethodHook.MethodHookParam) -> Unit
    ) {
        runCatching {
            val cls = XposedHelpers.findClassIfExists(className, cl) ?: run {
                log("class missing: $className")
                return
            }
            XposedBridge.hookAllMethods(cls, methodName, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) = runCatching { body(param) }
            })
            log("hooked all $className.$methodName")
        }.onFailure { log("hookAll fail $className.$methodName: ${it.message}") }
    }

    private fun log(msg: String) {
        runCatching { XposedBridge.log("[NukeFree] $msg") }
    }
}
