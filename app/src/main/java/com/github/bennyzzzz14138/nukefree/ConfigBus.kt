package com.github.bennyzzzz14138.nukefree

import android.content.Context
import java.io.File

/**
 * 配置中枢（微信侧文件存储）：
 *  - 配置文件：/data/data/com.tencent.mm/files/WechatXposed/nukefree.cfg（properties 格式）
 *  - 微信内长按菜单读写该文件（微信进程天然有权限）
 *  - hook 各功能在同一进程内直接读文件，开关改动重启微信后生效
 *  - 模块 App 无法直接访问微信私有目录，设置页仅展示说明与导出导入参考
 */
object ConfigBus {
    private const val DIR = "/data/data/com.tencent.mm/files/WechatXposed"
    private const val FILE = "$DIR/nukefree.cfg"

    fun configFile(): File = File(FILE)

    fun readAll(): MutableMap<String, String> {
        val map = LinkedHashMap<String, String>()
        runCatching {
            val f = configFile()
            if (f.exists()) {
                f.readLines().forEach { line ->
                    val i = line.indexOf('=')
                    if (i > 0) map[line.substring(0, i).trim()] = line.substring(i + 1).trim()
                }
            }
        }
        return map
    }

    fun getBool(key: String, def: Boolean = false): Boolean =
        readAll()[key]?.toBooleanStrictOrNull() ?: def

    fun getString(key: String, def: String = ""): String =
        readAll()[key] ?: def

    fun putAll(values: Map<String, String>) {
        runCatching {
            val f = configFile()
            f.parentFile?.mkdirs()
            val merged = readAll().apply { putAll(values) }
            f.writeText(merged.entries.joinToString("\n") { "${it.key}=${it.value}" })
        }
    }

    fun putBool(key: String, value: Boolean) = putAll(mapOf(key to value.toString()))
}
