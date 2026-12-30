package com.github.bennyzzzz14138.nukefree

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val selfActive = try {
            classLoader.loadClass("de.robv.android.xposed.XposedBridge")
            true
        } catch (_: Throwable) {
            false
        }
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainScreen(selfActive)
                }
            }
        }
    }
}

@Composable
private fun MainScreen(xposedLoaded: Boolean) {
    val context = LocalContext.current
    val scroll = rememberScrollState()
    var editing by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)) {
        Text("NukeFree", fontSize = 26.sp, color = MaterialTheme.colorScheme.primary)
        Text("纯本地运行 · 无服务器 · 无 VIP 限制", fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (xposedLoaded)
                    context.getString(R.string.status_active)
                else
                    context.getString(R.string.status_inactive),
                modifier = Modifier.padding(12.dp),
                fontSize = 14.sp
            )
        }
        Spacer(Modifier.height(12.dp))

        val toggles = listOf(
            LocalConfig.PREF_ANTI_REVOKE to context.getString(R.string.feat_anti_revoke) to context.getString(R.string.feat_anti_revoke_desc),
            LocalConfig.PREF_ANTI_MOMENTS_REVOKE to context.getString(R.string.feat_anti_moments_revoke) to context.getString(R.string.feat_anti_moments_revoke_desc),
            LocalConfig.PREF_RED_PACKET_TIP to context.getString(R.string.feat_red_packet_tip) to context.getString(R.string.feat_red_packet_tip_desc),
            LocalConfig.PREF_AUTO_ORIGINAL to context.getString(R.string.feat_auto_original) to context.getString(R.string.feat_auto_original_desc),
            LocalConfig.PREF_MESSAGE_TIME to context.getString(R.string.feat_message_time) to context.getString(R.string.feat_message_time_desc),
            LocalConfig.PREF_MODIFY_MESSAGE to context.getString(R.string.feat_modify_message) to context.getString(R.string.feat_modify_message_desc),
            LocalConfig.PREF_REPLACE_AVATAR to context.getString(R.string.feat_replace_avatar) to context.getString(R.string.feat_replace_avatar_desc),
            LocalConfig.PREF_ENCRYPTED_PIN to context.getString(R.string.feat_encrypted_pin) to context.getString(R.string.feat_encrypted_pin_desc),
            LocalConfig.PREF_AUTO_REPLY to context.getString(R.string.feat_auto_reply) to context.getString(R.string.feat_auto_reply_desc),
            LocalConfig.PREF_QUICK_PHRASE to context.getString(R.string.feat_quick_phrase) to context.getString(R.string.feat_quick_phrase_desc),
            LocalConfig.PREF_CLEAN_FOOTER to context.getString(R.string.feat_clean_footer) to context.getString(R.string.feat_clean_footer_desc),
            LocalConfig.PREF_STRICT_STEALTH to context.getString(R.string.feat_strict_stealth) to context.getString(R.string.feat_strict_stealth_desc),
            LocalConfig.PREF_UI_THEME to context.getString(R.string.feat_ui_theme) to context.getString(R.string.feat_ui_theme_desc),
            LocalConfig.PREF_CUSTOM_ACCENT to context.getString(R.string.feat_custom_accent) to context.getString(R.string.feat_custom_accent_desc),
            LocalConfig.PREF_CHAT_BG to context.getString(R.string.feat_chat_bg) to context.getString(R.string.feat_chat_bg_desc)
        )
        Text(context.getString(R.string.group_wechat), fontSize = 18.sp)
        toggles.forEach { (key, title, desc) ->
            var on by remember(key) { mutableStateOf(LocalConfig.getBool(context, key)) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontSize = 15.sp)
                    Text(desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = on, onCheckedChange = {
                    on = it
                    LocalConfig.setBool(context, key, it)
                })
            }
            if (key == LocalConfig.PREF_REPLACE_AVATAR) {
                Button(onClick = { editing = "avatar" }, modifier = Modifier.height(34.dp)) { Text("配置好友头像映射") }
            }
            if (key == LocalConfig.PREF_AUTO_REPLY) {
                Button(onClick = { editing = "reply" }, modifier = Modifier.height(34.dp)) { Text("配置关键词自动回复") }
            }
            if (key == LocalConfig.PREF_QUICK_PHRASE) {
                Button(onClick = { editing = "phrase" }, modifier = Modifier.height(34.dp)) { Text("配置快捷短语") }
            }
            if (key == LocalConfig.PREF_ENCRYPTED_PIN) {
                Button(onClick = { editing = "pin" }, modifier = Modifier.height(34.dp)) { Text("设置本地加密 PIN") }
            }
            if (key == LocalConfig.PREF_CLEAN_FOOTER) {
                Button(onClick = { editing = "discover" }, modifier = Modifier.height(34.dp)) { Text("隐藏发现页入口") }
            }
            Divider()
        }

        Spacer(Modifier.height(12.dp))
        Text(context.getString(R.string.group_tools), fontSize = 18.sp)
        Row {
            Button(onClick = {
                val json = LocalConfig.exportJson(context)
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("NukeFree", json))
                Toast.makeText(context, "配置已复制到剪贴板", Toast.LENGTH_SHORT).show()
            }) { Text("导出配置") }
            Spacer(Modifier.height(8.dp))
            Button(onClick = { editing = "import" }) { Text("导入配置") }
        }
        Row {
            Button(onClick = {
                val ok = runCatching {
                    Runtime.getRuntime().exec(arrayOf("am", "force-stop", "com.tencent.mm")).waitFor() == 0
                }.getOrDefault(false)
                Toast.makeText(context, if (ok) "已强行停止微信" else context.getString(R.string.toast_no_root), Toast.LENGTH_SHORT).show()
            }) { Text("强行停止微信") }
            Button(onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Bennyzzzz14138/NukeFree")))
            }) { Text("项目主页") }
        }
        Spacer(Modifier.height(12.dp))
        Text(context.getString(R.string.about_text), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    if (editing != null) {
        EditDialog(editing!!, onDismiss = { editing = null })
    }
}

@Composable
private fun EditDialog(kind: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(
        when (kind) {
            "avatar" -> LocalConfig.getAvatarMap(context).entries.joinToString("\n") { "${it.key}=${it.value}" }
            "reply" -> LocalConfig.getReplyRules(context).entries.joinToString("\n") { "${it.key}=${it.value}" }
            "phrase" -> LocalConfig.getQuickPhrases(context).joinToString("\n")
            "pin" -> LocalConfig.loadPin(context)
            "discover" -> LocalConfig.getHiddenDiscover(context).joinToString(",")
            else -> ""
        }
    ) }
    val label = when (kind) {
        "avatar" -> "wxid=头像HTTPS地址（每行一条）"
        "reply" -> "关键词=回复内容（每行一条）"
        "phrase" -> context.getString(R.string.label_phrase)
        "pin" -> context.getString(R.string.label_pin)
        "discover" -> "入口名称，英文逗号分隔（如：朋友圈,小程序）"
        else -> "粘贴导出的配置 JSON"
    }
    AlertDialogCompat(
        title = context.getString(R.string.dialog_title),
        label = label,
        value = text,
        onValueChange = { text = it },
        onConfirm = {
            when (kind) {
                "avatar" -> LocalConfig.setAvatarMap(context, LocalConfig.getAvatarMap(context) + parseMap(text))
                "reply" -> LocalConfig.setReplyRules(context, parseMap(text))
                "phrase" -> LocalConfig.setString(context, LocalConfig.KEY_PHRASES, text)
                "pin" -> LocalConfig.savePin(context, text.trim())
                "discover" -> LocalConfig.setString(context, LocalConfig.KEY_DISCOVER, text)
                "import" -> {
                    val n = LocalConfig.importJson(context, text.trim())
                    Toast.makeText(context, "已恢复 $n 项配置", Toast.LENGTH_SHORT).show()
                }
            }
            Toast.makeText(context, context.getString(R.string.toast_saved), Toast.LENGTH_SHORT).show()
            onDismiss()
        },
        onDismiss = onDismiss
    )
}

private fun parseMap(raw: String): Map<String, String> =
    raw.split("\n").mapNotNull { line ->
        val i = line.indexOf('=')
        if (i > 0) line.substring(0, i).trim() to line.substring(i + 1).trim() else null
    }.toMap()

@Composable
private fun AlertDialogCompat(
    title: String,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text(label) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { Button(onClick = onConfirm) { Text("保存") } },
        dismissButton = { Button(onClick = onDismiss) { Text("取消") } }
    )
}
