package com.github.bennyzzzz14138.nukefree

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.io.File
import java.io.IOException

/**
 * NukeFree 强模式伪装层（Java 侧）。
 *
 * 覆盖范围：
 *  1) 调用栈过滤（Throwable.getStackTrace / Thread.getAllStackTraces）
 *  2) Class.forName 单参探测本模块与 XposedBridge 时返回 ClassNotFoundException
 *     （双参 forName 与 ClassLoader.loadClass 留给框架，避免破坏 LSPosed）
 *  3) /proc/self/maps、status、attr/current 中注入库与 SELinux 痕迹行过滤
 *  4) File.exists / isFile / canRead / list / listFiles 隐藏 root/框架/模块路径
 *  5) SystemProperties.get 屏蔽框架/root/调试属性
 *  6) PackageManager 安装列表与 getPackageInfo 过滤本模块
 *  7) Runtime.exec / ProcessBuilder 拦截 su / magisk / frida 探测
 *  8) Debug.isDebuggerConnected 恒 false
 *
 * 边界（仍然必须清楚）：
 *  - native 层 maps、ART hook 元数据、SELinux context 无法仅靠 Java hook 彻底抹除；
 *  - 微信服务端风控基于账号行为与设备指纹，本地伪装无法覆盖；
 *  - 防撤回导致本机消息状态与服务器不一致，属于行为层风险；
 *  - 所有 hook 均为 fail-open，异常直接放行，不会导致微信闪退。
 *  - 默认开启，若遇到兼容性问题可在 NukeFree 设置中关闭「强模式伪装」。
 */
object AntiDetection {

    private const val SELF_PACKAGE = "com.github.bennyzzzz14138.nukefree"

    private val HIDDEN_CLASS_TOKENS = listOf(
        "com.github.bennyzzzz14138.nukefree",
        "de.robv.android.xposed.XposedBridge",
        "de.robv.android.xposed.XposedHelpers",
        "org.lsposed.lspd"
    )

    private val HIDDEN_PROP_PREFIXES = listOf(
        "ro.xposed", "ro.magisk", "ro.lsposed", "persist.xposed", "zygisk",
        "ro.kernel.qemu", "ro.debuggable", "ro.secure", "ro.su", "persist.magisk"
    )

    private val HIDDEN_PATH_TOKENS = listOf(
        "nukefree", "WechatXposed", "libnuke", "xposed_init",
        "xposed", "lsposed", "magisk", "kernelsu", "apatch", "zygisk",
        "riru", "frida", "substrate", "cydia", "/su", "su/bin",
        "/data/adb", "dsh-root", "shizuku"
    )

    private val HIDDEN_PROC_TOKENS = listOf(
        "xposed", "lsposed", "magisk", "kernelsu", "apatch", "zygisk",
        "riru", "frida", "substrate", "nukefree", "libdsh", "inject",
        "u:r:su", "u:r:magisk", "u:r:ksu", "u:r:adbroot", "u:r:shell"
    )

    private val HIDDEN_PM_PACKAGES = listOf(
        SELF_PACKAGE, "de.robv.android.xposed.installer",
        "org.lsposed.manager", "com.topjohnwu.magisk",
        "me.weishu.kernelsu", "com.ts.apatch", "org.frida"
    )

    private val SU_TOKENS = listOf(
        "/su", "su -", "/magisk", "/kernelsu", "frida-server",
        "xposed", "lsposed", "zygisk", "getprop ro.xposed"
    )

    fun install(cl: ClassLoader) {
        // 1) Throwable.getStackTrace：裁掉本模块与 Xposed 帧
        runCatching {
            XposedBridge.hookMethod(
                Throwable::class.java.getDeclaredMethod("getStackTrace"),
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val arr = param.result as? Array<*> ?: return
                        val filtered = arr.filter { elem ->
                            val s = elem.toString()
                            HIDDEN_CLASS_TOKENS.none { s.contains(it, true) }
                        }
                        if (filtered.size != arr.size) param.result = filtered.toTypedArray()
                    }
                }
            )
        }

        // 2) Thread.getAllStackTraces
        runCatching {
            XposedBridge.hookMethod(
                Thread::class.java.getDeclaredMethod("getAllStackTraces"),
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val map = param.result as? MutableMap<*, *> ?: return
                        val it = map.entries.iterator()
                        while (it.hasNext()) {
                            val e = it.next()
                            val arr = e.value as? Array<*> ?: continue
                            val filtered = arr.filter { elem ->
                                val s = elem.toString()
                                HIDDEN_CLASS_TOKENS.none { token -> s.contains(token, true) }
                            }
                            if (filtered.size == arr.size) continue
                            @Suppress("UNCHECKED_CAST")
                            (map as MutableMap<Any, Any>)[e.key as Any] = filtered.toTypedArray()
                        }
                    }
                }
            )
        }

        // 3) Class.forName(String) 单参探测：框架用双参/loadClass，不受影响
        runCatching {
            XposedBridge.hookMethod(
                Class::class.java.getDeclaredMethod("forName", String::class.java),
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val name = param.args[0] as? String ?: return
                        if (HIDDEN_CLASS_TOKENS.any { name.startsWith(it) }) {
                            param.throwable = ClassNotFoundException(name)
                        }
                    }
                }
            )
        }

        // 4) BufferedReader.readLine：过滤 maps/status/attr 中的注入与 SELinux 痕迹行
        runCatching {
            XposedBridge.hookMethod(
                java.io.BufferedReader::class.java.getDeclaredMethod("readLine"),
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val line = param.result as? String ?: return
                        if (line.length > 512) return
                        val looksLikeProc = line.contains('/') || line.contains(".so") ||
                            line.contains("u:r:") || line.contains("ro.")
                        if (looksLikeProc && HIDDEN_PROC_TOKENS.any { line.contains(it, true) }) {
                            param.result = ""
                        }
                    }
                }
            )
        }

        // 5) File 路径探测
        for (m in listOf("exists", "isFile", "isDirectory", "canRead", "canExecute")) {
            runCatching {
                XposedBridge.hookMethod(
                    File::class.java.getDeclaredMethod(m),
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
        }
        for (m in listOf("list", "listFiles")) {
            runCatching {
                XposedBridge.hookAllMethods(File::class.java, m, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val arr = param.result as? Array<*> ?: return
                        val filtered = arr.filter { elem ->
                            val s = elem?.toString().orEmpty()
                            HIDDEN_PATH_TOKENS.none { s.contains(it, true) }
                        }
                        if (filtered.size != arr.size) {
                            param.result = java.lang.reflect.Array.newInstance(
                                arr.javaClass.componentType, filtered.size
                            ).also { out ->
                                filtered.forEachIndexed { i, v -> java.lang.reflect.Array.set(out, i, v) }
                            }
                        }
                    }
                })
            }
        }

        // 6) SystemProperties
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

        // 7) PackageManager：从安装列表与查询中移除本模块及框架管理器
        runCatching {
            val apm = XposedHelpers.findClassIfExists("android.app.ApplicationPackageManager", cl)
            if (apm != null) {
                XposedBridge.hookAllMethods(apm, "getInstalledPackages", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        filterParcelList(param, "packageName")
                    }
                })
                XposedBridge.hookAllMethods(apm, "getInstalledApplications", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        filterParcelList(param, "packageName")
                    }
                })
                XposedBridge.hookAllMethods(apm, "getPackageInfo", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val pkg = param.args.firstOrNull() as? String ?: return
                        if (pkg in HIDDEN_PM_PACKAGES) {
                            param.throwable = android.content.pm.PackageManager.NameNotFoundException(pkg)
                        }
                    }
                })
                XposedBridge.hookAllMethods(apm, "getApplicationInfo", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val pkg = param.args.firstOrNull() as? String ?: return
                        if (pkg in HIDDEN_PM_PACKAGES) {
                            param.throwable = android.content.pm.PackageManager.NameNotFoundException(pkg)
                        }
                    }
                })
            }
        }

        // 8) Runtime.exec / ProcessBuilder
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
        runCatching {
            XposedBridge.hookMethod(
                ProcessBuilder::class.java.getDeclaredConstructor(java.util.List::class.java),
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val pb = param.thisObject as ProcessBuilder
                        val cmd = pb.command().joinToString(" ")
                        if (SU_TOKENS.any { cmd.contains(it, true) }) {
                            param.throwable = IOException("No such file or directory")
                        }
                    }
                }
            )
        }

        // 9) Debug.isDebuggerConnected
        runCatching {
            XposedBridge.hookMethod(
                android.os.Debug::class.java.getDeclaredMethod("isDebuggerConnected"),
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        param.result = false
                    }
                }
            )
        }
    }

    private fun filterParcelList(param: XC_MethodHook.MethodHookParam, field: String) {
        val list = param.result as? MutableList<*> ?: return
        val it = list.iterator()
        while (it.hasNext()) {
            val item = it.next() ?: continue
            val pkg = runCatching {
                item.javaClass.getField(field).get(item) as? String
            }.getOrNull() ?: continue
            if (pkg in HIDDEN_PM_PACKAGES) it.remove()
        }
    }
}
