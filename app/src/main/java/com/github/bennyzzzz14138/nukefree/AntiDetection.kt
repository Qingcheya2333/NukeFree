package com.github.bennyzzzz14138.nukefree

import android.content.pm.PackageManager
import android.os.Debug
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Chain
import io.github.libxposed.api.XposedInterface.Hooker
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.lang.reflect.Executable

/**
 * NukeFree 强模式伪装层（libxposed API 102 链式拦截）。
 *
 * 覆盖范围与旧版一致：
 *  1) 调用栈过滤（Throwable.getStackTrace / Thread.getAllStackTraces）
 *  2) Class.forName 单参探测本模块与框架类时返回 ClassNotFoundException
 *  3) BufferedReader.readLine 过滤 /proc/self/maps、status、attr 中的注入与 SELinux 痕迹行
 *  4) File.exists / isFile / isDirectory / canRead / canExecute / list / listFiles 隐藏路径
 *  5) SystemProperties.get 屏蔽框架/root/调试属性
 *  6) PackageManager 安装列表与 getPackageInfo/getApplicationInfo 过滤本模块
 *  7) Runtime.exec / ProcessBuilder 拦截 su / magisk / frida 探测
 *  8) Debug.isDebuggerConnected 恒 false
 *
 * 边界（仍然必须清楚）：
 *  - native 层 maps、ART hook 元数据、SELinux context 无法仅靠 Java hook 彻底抹除；
 *  - 微信服务端风控基于账号行为与设备指纹，本地伪装无法覆盖；
 *  - 所有 hook fail-open：hooker 异常由框架 exceptionMode=protective 兜住，不影响微信。
 */
object AntiDetection {

    private const val SELF_PACKAGE = "com.github.bennyzzzz14138.nukefree"

    private val HIDDEN_CLASS_TOKENS = listOf(
        SELF_PACKAGE,
        "de.robv.android.xposed.XposedBridge",
        "de.robv.android.xposed.XposedHelpers",
        "io.github.libxposed",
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

    private lateinit var xp: XposedInterface

    private fun log(msg: String) = runCatching { xp.log(Log.INFO, "NukeFree-Stealth", msg) }
    private fun logErr(msg: String, t: Throwable) =
        runCatching { xp.log(Log.ERROR, "NukeFree-Stealth", msg, t) }

    fun install(xposed: XposedInterface, cl: ClassLoader) {
        xp = xposed

        // 1) Throwable.getStackTrace：裁掉本模块与框架帧
        hookAfter("stealth.stacktrace", Throwable::class.java.getDeclaredMethod("getStackTrace")) { chain, result ->
            val arr = result as? Array<*> ?: return@hookAfter result
            val filtered = arr.filter { elem ->
                val s = elem.toString()
                HIDDEN_CLASS_TOKENS.none { s.contains(it, true) }
            }
            if (filtered.size != arr.size) throw ReplaceSignal(filtered.toTypedArray())
        }

        // 2) Thread.getAllStackTraces
        hookAfter("stealth.allstacks", Thread::class.java.getDeclaredMethod("getAllStackTraces")) { chain, result ->
            val map = result as? MutableMap<*, *> ?: return@hookAfter result
            val it = map.entries.iterator()
            var changed = false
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
                changed = true
            }
            if (changed) throw ReplaceSignal(map)
        }

        // 3) Class.forName(String) 单参探测
        hookBefore("stealth.forname", Class::class.java.getDeclaredMethod("forName", String::class.java)) { chain ->
            val name = chain.args.firstOrNull() as? String ?: return@hookBefore
            if (HIDDEN_CLASS_TOKENS.any { name.startsWith(it) }) {
                throw ReplaceSignal(null)
            }
        }

        // 4) BufferedReader.readLine：过滤 proc 文件痕迹行
        hookAfter("stealth.readline", BufferedReader::class.java.getDeclaredMethod("readLine")) { chain, result ->
            val line = result as? String ?: return@hookAfter result
            if (line.length > 512) return@hookAfter result
            val looksLikeProc = line.contains('/') || line.contains(".so") ||
                line.contains("u:r:") || line.contains("ro.")
            if (looksLikeProc && HIDDEN_PROC_TOKENS.any { line.contains(it, true) }) {
                throw ReplaceSignal("")
            }
        }

        // 5) File 路径探测
        for (m in listOf("exists", "isFile", "isDirectory", "canRead", "canExecute")) {
            hookBefore("stealth.file.$m", File::class.java.getDeclaredMethod(m)) { chain ->
                val path = (chain.thisObject as? File)?.absolutePath.orEmpty()
                if (HIDDEN_PATH_TOKENS.any { path.contains(it, true) }) {
                    throw ReplaceSignal(false)
                }
            }
        }
        hookAfter("stealth.file.list", File::class.java.getDeclaredMethod("list")) { chain, result ->
            val arr = result as? Array<*> ?: return@hookAfter result
            filterPathArray(chain, arr)
        }
        val listFiles = File::class.java.declaredMethods.filter { it.name == "listFiles" }
        for (m in listFiles) {
            hookAfter("stealth.file.listFiles", m) { chain, result ->
                val arr = result as? Array<*> ?: return@hookAfter result
                filterPathArray(chain, arr)
            }
        }

        // 6) SystemProperties
        findClass(cl, "android.os.SystemProperties")?.let { sp ->
            val gets = sp.declaredMethods.filter { it.name == "get" }
            for (m in gets) {
                hookBefore("stealth.prop", m) { chain ->
                    val key = chain.args.firstOrNull() as? String ?: return@hookBefore
                    if (HIDDEN_PROP_PREFIXES.any { key.startsWith(it, true) }) {
                        throw ReplaceSignal("")
                    }
                }
            }
        }

        // 7) PackageManager
        findClass(cl, "android.app.ApplicationPackageManager")?.let { apm ->
            for (name in listOf("getInstalledPackages", "getInstalledApplications")) {
                for (m in apm.declaredMethods.filter { it.name == name }) {
                    hookAfter("stealth.pm.$name", m) { chain, result ->
                        val list = result as? MutableList<*> ?: return@hookAfter result
                        val it = list.iterator()
                        var changed = false
                        while (it.hasNext()) {
                            val item = it.next() ?: continue
                            val pkg = runCatching {
                                item.javaClass.getField("packageName").get(item) as? String
                            }.getOrNull() ?: continue
                            if (pkg in HIDDEN_PM_PACKAGES) { it.remove(); changed = true }
                        }
                        if (changed) throw ReplaceSignal(list)
                    }
                }
            }
            for (name in listOf("getPackageInfo", "getApplicationInfo")) {
                for (m in apm.declaredMethods.filter { it.name == name }) {
                    hookBefore("stealth.pm.$name", m) { chain ->
                        val pkg = chain.args.firstOrNull() as? String ?: return@hookBefore
                        if (pkg in HIDDEN_PM_PACKAGES) {
                            throw ReplaceSignal(null)
                            throw PackageManager.NameNotFoundException(pkg)
                        }
                    }
                }
            }
        }

        // 8) Runtime.exec / ProcessBuilder
        for (m in Runtime::class.java.declaredMethods.filter { it.name == "exec" }) {
            hookBefore("stealth.exec", m) { chain ->
                val cmd = when (val a = chain.args.firstOrNull()) {
                    is String -> a
                    is Array<*> -> a.joinToString(" ")
                    else -> return@hookBefore
                }
                if (SU_TOKENS.any { cmd.contains(it, true) }) {
                    throw ReplaceSignal(null)
                    throw IOException("No such file or directory")
                }
            }
        }
        val pbCtor = ProcessBuilder::class.java.getDeclaredConstructor(java.util.List::class.java)
        hookBefore("stealth.processbuilder", pbCtor) { chain ->
            val list = chain.args.firstOrNull() as? List<*> ?: return@hookBefore
            val cmd = list.joinToString(" ")
            if (SU_TOKENS.any { cmd.contains(it, true) }) {
                throw ReplaceSignal(null)
                throw IOException("No such file or directory")
            }
        }

        // 9) Debug.isDebuggerConnected
        hookBefore("stealth.debug", Debug::class.java.getDeclaredMethod("isDebuggerConnected")) { _ ->
            throw ReplaceSignal(false)
        }

        log("stealth installed")
    }

    private fun filterPathArray(chain: Chain, arr: Array<*>) {
        val filtered = arr.filter { elem ->
            val s = elem?.toString().orEmpty()
            HIDDEN_PATH_TOKENS.none { s.contains(it, true) }
        }
        if (filtered.size != arr.size) {
            val out = java.lang.reflect.Array.newInstance(arr.javaClass.componentType, filtered.size)
            filtered.forEachIndexed { i, v -> java.lang.reflect.Array.set(out, i, v) }
            throw ReplaceSignal(out)
        }
    }

    private fun findClass(cl: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, cl) }.getOrNull()

    // ---- 通用 hook 包装：before 改参数/短路，after 改返回值 ----
    // libxposed 102 拦截器在 intercept 返回最终结果；短路 = 不调 proceed。
    // before body 通过抛出 ReplaceSignal(value) 表示短路，包装层捕获并返回 value。

    private class ReplaceSignal(val value: Any?) : Throwable()

    private fun hookBefore(tag: String, ex: Executable, body: (Chain) -> Unit) {
        runCatching {
            xp.hook(ex).setId(tag).intercept(object : Hooker {
                override fun intercept(chain: Chain): Any? = try {
                    body(chain)
                    chain.proceed()
                } catch (r: ReplaceSignal) {
                    r.value
                }
            })
            log("hooked $tag")
        }.onFailure { logErr("hook fail $tag", it) }
    }

    private fun hookAfter(tag: String, ex: Executable, body: (Chain, Any?) -> Any?) {
        runCatching {
            xp.hook(ex).setId(tag).intercept(object : Hooker {
                override fun intercept(chain: Chain): Any? {
                    val result = chain.proceed()
                    return try {
                        body(chain, result) ?: result
                    } catch (r: ReplaceSignal) {
                        r.value
                    } catch (t: Throwable) {
                        logErr("hooker err $tag", t)
                        result
                    }
                }
            })
            log("hooked $tag")
        }.onFailure { logErr("hook fail $tag", it) }
    }
}
