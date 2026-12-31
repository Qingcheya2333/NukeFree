package com.github.bennyzzzz14138.nukefree

import android.app.Activity
import android.app.AlertDialog
import android.widget.EditText
import com.github.bennyzzzz14138.nukefree.WxHost

/** 微信内设置菜单（供长按 + / 皮肤齿轮 / me 卡共用） */
object MenuDialogs {

    fun showLocalMenu(act: Activity) {
        val items = arrayOf(
            "防撤回（文字/图片）", "朋友圈防撤回", "红包/转账提醒", "发送原图默认开启",
            "消息精确时间", "修改聊天记录（新）", "替换好友头像", "自动回复",
            "快捷短语", "支付 PIN 加密", "清理发现页", "强模式伪装", "浅色皮肤（侧栏+面板）",
            "导出/导入配置", "关于 NukeFree"
        )
        val checked = booleanArrayOf(
            ConfigBus.getBool(LocalConfig.PREF_ANTI_REVOKE), ConfigBus.getBool(LocalConfig.PREF_ANTI_MOMENTS_REVOKE),
            ConfigBus.getBool(LocalConfig.PREF_RED_PACKET_TIP), ConfigBus.getBool(LocalConfig.PREF_AUTO_ORIGINAL),
            ConfigBus.getBool(LocalConfig.PREF_MESSAGE_TIME), ConfigBus.getBool(LocalConfig.PREF_MODIFY_MESSAGE),
            ConfigBus.getBool(LocalConfig.PREF_REPLACE_AVATAR), ConfigBus.getBool(LocalConfig.PREF_AUTO_REPLY),
            ConfigBus.getBool(LocalConfig.PREF_QUICK_PHRASE), ConfigBus.getBool(LocalConfig.PREF_ENCRYPTED_PIN),
            ConfigBus.getBool(LocalConfig.PREF_CLEAN_FOOTER), ConfigBus.getBool(LocalConfig.PREF_STRICT_STEALTH, true),
            ConfigBus.getBool(LocalConfig.PREF_UI_SKIN), false, false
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
                        .onFailure { }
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

    fun showConfigTransfer(act: Activity) {
        val input = android.widget.EditText(act).apply { hint = "粘贴导出的配置 JSON 以导入；留空仅导出" }
        android.app.AlertDialog.Builder(act).setTitle("导出/导入配置").setView(input)
            .setPositiveButton("导出") { _, _ ->
                val json = WxHost.context?.let { LocalConfig.exportJson(it) } ?: "{}"
                android.app.AlertDialog.Builder(act).setTitle("配置 JSON（全本地）")
                    .setMessage(json).setPositiveButton("关闭", null).show()
            }
            .setNegativeButton("导入") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    val n = WxHost.context?.let { LocalConfig.importJson(it, text) } ?: 0
                    android.app.AlertDialog.Builder(act).setTitle("导入完成")
                        .setMessage("已恢复 $n 项本地配置").setPositiveButton("关闭", null).show()
                }
            }
            .show()
    }

}
