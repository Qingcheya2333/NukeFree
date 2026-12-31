package com.github.bennyzzzz14138.nukefree

import android.content.Context
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

/**
 * 配置中枢（libxposed 102）：
 *  - 模块 App 侧：经 XposedServiceHelper 绑定框架服务，把开关写进 RemotePreferences
 *    （group = "nukefree_config"），微信进程里的 hook 通过 XposedInterface.getRemotePreferences
 *    读同一 group —— 这是 API 102 下模块 App 与 hook 进程共享配置的唯一官方通道
 *    （新框架不再 hook 模块 App 自己，MODE_PRIVATE SharedPreferences 无法跨进程）。
 *  - 服务未绑定（框架没装/未启用模块）时回退 App 本地 SharedPreferences，
 *    保证设置页仍可用；启用模块后以远程配置为准。
 *  - 复杂数据（头像映射/回复规则/快捷短语/隐藏列表）存 JSON 字符串键，两端同构解析。
 */
object ConfigBus {

    const val GROUP = "nukefree_config"

    @Volatile
    private var service: XposedService? = null

    /** 在模块 App 的 Application.onCreate 里调用 */
    fun init() {
        runCatching {
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(s: XposedService) {
                    service = s
                }

                override fun onServiceDied(s: XposedService) {
                    if (service === s) service = null
                }
            })
        }
    }

    private fun remote(): android.content.SharedPreferences? = try {
        service?.getRemotePreferences(GROUP)
    } catch (_: Throwable) {
        null
    }

    private fun local(ctx: Context): android.content.SharedPreferences =
        ctx.getSharedPreferences("nukefree_local_fallback", Context.MODE_PRIVATE)

    fun isRemoteAvailable(): Boolean = remote() != null

    fun putBool(ctx: Context, key: String, value: Boolean) {
        val ed = remote()?.edit()
        if (ed != null) {
            ed.putBoolean(key, value).apply()
        } else {
            local(ctx).edit().putBoolean(key, value).apply()
        }
        LocalConfig.setBool(ctx, key, value) // 本地镜像，导出/导入仍完整
    }

    fun getBool(ctx: Context, key: String, def: Boolean = false): Boolean {
        remote()?.let { return it.getBoolean(key, LocalConfig.getBool(ctx, key, def)) }
        return LocalConfig.getBool(ctx, key, def)
    }

    fun putString(ctx: Context, key: String, value: String) {
        remote()?.edit()?.putString(key, value)?.apply()
        LocalConfig.setString(ctx, key, value)
    }

    fun getString(ctx: Context, key: String, def: String = ""): String {
        remote()?.let { return it.getString(key, LocalConfig.getString(ctx, key, def)) }
        return LocalConfig.getString(ctx, key, def)
    }

    /** hook 进程侧只读入口（key 同构） */
    fun hookBool(prefs: android.content.SharedPreferences, key: String, def: Boolean): Boolean =
        prefs.getBoolean(key, def)

    fun hookString(prefs: android.content.SharedPreferences, key: String, def: String): String =
        prefs.getString(key, def) ?: def
}
