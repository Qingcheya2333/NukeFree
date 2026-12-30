package com.github.bennyzzzz14138.nukefree

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.io.File
import java.io.IOException

/**
 * NukeFree 轻量伪装层（Java 侧，保守实现）。
 *
 * 只隐藏「本模块自身」与常见 root/框架属性，不全局拦截 XposedBridge 的类加载，
 * 避免破坏 LSPosed 与微信自身的运行时。
 *
 * 能力边界（必须清楚）：
 *  - LSPosed/Zygisk 在 native maps、SELinux context、/proc/self/maps、
 *    ART hook 元数据中的痕迹无法靠 Java 层 hook 消除；
 *  - 微信服务端风控基于账号行为与设备指纹，本地伪装无法覆盖；
 *  - 防撤回等改动本机消息状态的功能，可能与服务器状态出现差异，属于行为层风险；
 *  - 所有 hook fail-open，异常直接放行。
 */
object AntiDetection {

    private const val SELF_PACKAGE = "com.github.bennyzzzz14138.nukefree"

    private val HIDDEN_PROP_PREFIXES = listOf(
        "ro.xposed", "ro.magisk", "ro.lsposed", "persist.xposed", "zygisk"
    )

    private val HIDDEN_PATH_TOKENS = listOf(
        "nukefree", "WechatXposed", "libnuke", "xposed_init"
    )

    private val SU_TOKENS = listOf("/su", "su -", "/magisk", "/kernelsu", "frida-server")

    fun install(cl: ClassLoader) {
        // 1) 过滤调用栈中暴露本模块包名的帧（不影响宿主/Xposed 其他帧）
        runCatching {
            XposedBridge.hookMethod(
                Throwable::class.java.getDeclaredMethod("getStackTrace"),
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val arr = param.result as? Array<*> ?: return
                        val filtered = arr.filter { elem ->
                            !elem.toString().contains(SELF_PACKAGE, true)
                        }
                        if (filtered.size != arr.size) param.result = filtered.toTypedArray()
                    }
                }
            )
        }

        // 2) 只对本模块自身的类探测返回 ClassNotFoundException
        runCatching {
            XposedBridge.hookMethod(
                Class::class.java.getDeclaredMethod("forName", String::class.java),
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val name = param.args[0] as? String ?: return
                        if (name.startsWith(SELF_PACKAGE)) {
                            param.throwable = ClassNotFoundException(name)
                        }
                    }
                }
            )
        }

        // 3) File.exists：隐藏本模块安装路径（不动 /system/bin/su 等系统文件）
        runCatching {
            XposedBridge.hookMethod(
                File::class.java.getDeclaredMethod("exists"),
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val path = (param.thisObject as? File)?.absolutePath.orEmpty()
                        if (HIDDEN_PATH_TOKENS.any { path.contains(it, true) }) {
                            param.result = false
                        }
                    }
                }
            )
        }

        // 4) 常见 Xposed/Magisk 系统属性返回空串
        runCatching {
            XposedHelpers.findClassIfExists("android.os.SystemProperties", cl)?.let { sp ->
                XposedBridge.hookAllMethods(sp, "get", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val key = param.args.firstOrNull() as? String ?: return
                        if (HIDDEN_PROP_PREFIXES.any { key.startsWith(it, true) }) {
                            param.result = ""
                        }
                    }
                })
            }
        }

        // 5) 拦截显式 su/magisk/frida 命令探测
        runCatching {
            XposedBridge.hookAllMethods(Runtime::class.java, "exec", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val cmd = when (val a = param.args.firstOrNull()) {
                        is String -> a
                        is Array<*> -> a.joinToString(" ")
                        else -> return
                    }
                    if (SU_TOKENS.any { cmd.contains(it, true) }) {
                        param.throwable = IOException("No such file or directory")
                    }
                }
            })
        }
    }
}
