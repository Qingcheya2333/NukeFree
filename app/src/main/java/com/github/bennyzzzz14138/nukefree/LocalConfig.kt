package com.github.bennyzzzz14138.nukefree

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 100% local configuration. No network, no account, no activation, no VIP flag.
 * Feature toggles are plain booleans; sensitive values (payment PIN) use AES-256-GCM
 * with a device-local key stored in SharedPreferences.
 */
object LocalConfig {
    private const val NAME = "nukefree_local_config"
    private const val KEY_DEVICE_SECRET = "device_secret"
    private const val KEY_PIN_CIPHER = "payment_pin_cipher"
    private const val KEY_AVATAR_MAP = "avatar_map"
    private const val KEY_REPLY_RULES = "reply_rules"
    private const val KEY_QUICK_PHRASES = "quick_phrases"
    private const val KEY_HIDDEN_DISCOVER = "hidden_discover"
    private const val KEY_UI_THEME = "ui_theme"
    private const val KEY_UI_ACCENT = "ui_accent_color"
    private const val KEY_CHAT_BG_COLOR = "chat_bg_color"
    private const val KEY_CHAT_BG_IMAGE = "chat_bg_image_path"
    private const val AES_GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun getBool(context: Context, key: String, default: Boolean = false): Boolean =
        prefs(context).getBoolean(key, default)

    fun setBool(context: Context, key: String, value: Boolean) {
        prefs(context).edit().putBoolean(key, value).apply()
    }

    fun getString(context: Context, key: String, default: String = ""): String =
        prefs(context).getString(key, default) ?: default

    fun setString(context: Context, key: String, value: String) {
        prefs(context).edit().putString(key, value).apply()
    }

    fun exportJson(context: Context): String {
        val p = prefs(context).all
        val sb = StringBuilder("{\n")
        p.entries.forEachIndexed { idx, (k, v) ->
            val encoded = when (v) {
                is Boolean -> if (v) "true" else "false"
                is String -> "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
                else -> "\"\""
            }
            sb.append("  \"").append(k).append("\": ").append(encoded)
            if (idx < p.size - 1) sb.append(",")
            sb.append("\n")
        }
        return sb.append("}\n").toString()
    }

    fun importJson(context: Context, json: String): Int {
        val regex = Regex("\"([^\"]+)\"\\s*:\\s*(true|false|\"(?:[^\"\\\\]|\\\\.)*\")")
        val editor = prefs(context).edit()
        var count = 0
        for (m in regex.findAll(json)) {
            val k = m.groupValues[1]
            val raw = m.groupValues[2]
            when {
                raw == "true" -> editor.putBoolean(k, true)
                raw == "false" -> editor.putBoolean(k, false)
                raw.startsWith("\"") -> editor.putString(k, raw.trim('"').replace("\\n", "\n").replace("\\\"", "\""))
                else -> continue
            }
            count++
        }
        editor.apply()
        return count
    }

    private fun deviceKey(context: Context): SecretKeySpec {
        val p = prefs(context)
        var b64 = p.getString(KEY_DEVICE_SECRET, null)
        if (b64 == null) {
            val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
            b64 = Base64.encodeToString(raw, Base64.NO_WRAP)
            p.edit().putString(KEY_DEVICE_SECRET, b64).apply()
        }
        return SecretKeySpec(Base64.decode(b64, Base64.NO_WRAP), "AES")
    }

    fun savePin(context: Context, pin: String) {
        if (pin.isEmpty()) {
            prefs(context).edit().remove(KEY_PIN_CIPHER).apply()
            return
        }
        val iv = ByteArray(GCM_IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deviceKey(context), GCMParameterSpec(AES_GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(pin.toByteArray(Charsets.UTF_8))
        val blob = Base64.encodeToString(iv + ct, Base64.NO_WRAP)
        prefs(context).edit().putString(KEY_PIN_CIPHER, blob).apply()
    }

    fun loadPin(context: Context): String {
        val blob = prefs(context).getString(KEY_PIN_CIPHER, null) ?: return ""
        return try {
            val data = Base64.decode(blob, Base64.NO_WRAP)
            val iv = data.copyOfRange(0, GCM_IV_BYTES)
            val ct = data.copyOfRange(GCM_IV_BYTES, data.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deviceKey(context), GCMParameterSpec(AES_GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun getAvatarMap(context: Context): Map<String, String> =
        parsePairs(getString(context, KEY_AVATAR_MAP))

    fun setAvatarMap(context: Context, map: Map<String, String>) {
        setString(context, KEY_AVATAR_MAP, map.entries.joinToString("\n") { "${it.key}=${it.value}" })
    }

    fun getReplyRules(context: Context): Map<String, String> =
        parsePairs(getString(context, KEY_REPLY_RULES))

    fun setReplyRules(context: Context, map: Map<String, String>) {
        setString(context, KEY_REPLY_RULES, map.entries.joinToString("\n") { "${it.key}=${it.value}" })
    }

    fun getQuickPhrases(context: Context): List<String> =
        getString(context, KEY_QUICK_PHRASES).split("\n").map { it.trim() }.filter { it.isNotEmpty() }

    fun getHiddenDiscover(context: Context): Set<String> =
        getString(context, KEY_HIDDEN_DISCOVER).split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    private fun parsePairs(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return raw.split("\n").mapNotNull { line ->
            val i = line.indexOf('=')
            if (i > 0) line.substring(0, i).trim() to line.substring(i + 1).trim() else null
        }.toMap()
    }

    const val PREF_ANTI_REVOKE = "feat_anti_revoke"
    const val PREF_ANTI_MOMENTS_REVOKE = "feat_anti_moments_revoke"
    const val PREF_RED_PACKET_TIP = "feat_red_packet_tip"
    const val PREF_AUTO_ORIGINAL = "feat_auto_original"
    const val PREF_MESSAGE_TIME = "feat_message_time"
    const val PREF_MODIFY_MESSAGE = "feat_modify_message"
    const val PREF_REPLACE_AVATAR = "feat_replace_avatar"
    const val PREF_ENCRYPTED_PIN = "feat_encrypted_pin"
    const val PREF_AUTO_REPLY = "feat_auto_reply"
    const val PREF_QUICK_PHRASE = "feat_quick_phrase"
    const val PREF_CLEAN_FOOTER = "feat_clean_footer"
    const val PREF_STRICT_STEALTH = "feat_strict_stealth"
    const val PREF_UI_THEME = "feat_ui_theme"
    const val PREF_CUSTOM_ACCENT = "feat_custom_accent"
    const val PREF_CHAT_BG = "feat_chat_bg"
    const val KEY_THEME = KEY_UI_THEME
    const val KEY_ACCENT = KEY_UI_ACCENT
    const val KEY_BG_COLOR = KEY_CHAT_BG_COLOR
    const val KEY_BG_IMAGE = KEY_CHAT_BG_IMAGE
    const val KEY_AVATARS = KEY_AVATAR_MAP
    const val KEY_REPLIES = KEY_REPLY_RULES
    const val KEY_PHRASES = KEY_QUICK_PHRASES
    const val KEY_DISCOVER = KEY_HIDDEN_DISCOVER
}
