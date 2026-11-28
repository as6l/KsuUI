@file:Suppress("UNUSED_PARAMETER", "unused")

package me.weishu.kernelsu.ui.util

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.weishu.kernelsu.Natives
import me.weishu.kernelsu.ksuApp
import me.weishu.kernelsu.core.tasks.ProbeResult
import org.json.JSONArray
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipInputStream

/**
 * TOY BUILD — 玩具版 KsuCli。
 *
 * 这里不再有任何 root shell / ksud / libksud.so 调用，全部是空操作：
 *  - rootAvailable() 恒为 true（配合 Natives.isManager，主页永远显示“工作中”）
 *  - 模块相关操作只改内存里的假数据，重启/杀进程后即消失
 *  - 安装模块时只从 ZIP 里读 module.prop，用来显示模块信息，不做任何解压和写入
 */

private const val TAG = "KsuCli"

/** 内存里的假模块表：module id -> module.prop 内容 */
private val toyModules = LinkedHashMap<String, Map<String, String>>()


// ---------------- shell：全部禁用 ----------------

fun execKsud(args: String, newShell: Boolean = false, globalMnt: Boolean = false): Boolean {
    Log.i(TAG, "toy: ignore ksud command: $args")
    return true
}

suspend fun getFeatureStatus(feature: String): String = "supported"

suspend fun getFeaturePersistValue(feature: String): Long? = 1L

suspend fun getFeatureValue(feature: String): Long? = 1L

/** 玩具版：不需要 root 也是“工作中” */
fun rootAvailable(): Boolean = true


fun forceStopApp(packageName: String, userId: Int? = null) {
    Log.i(TAG, "toy: ignore forceStopApp($packageName)")
}

fun launchApp(packageName: String, userId: Int? = null) {
    Log.i(TAG, "toy: ignore launchApp($packageName)")
}

fun restartApp(packageName: String, userId: Int? = null) {
    Log.i(TAG, "toy: ignore restartApp($packageName)")
}


fun removeAsRoot(path: String): Boolean = true

// ---------------- 模块：只解析 module.prop ----------------

/**
 * 从 ZIP 中读取 module.prop（只读这一个条目，遇到就停），解析成 map。
 * 不做解压、不校验、不写入 /data/adb/modules。
 */
fun readModuleProp(uri: Uri): Map<String, String>? {
    val resolver = ksuApp.contentResolver
    val props = LinkedHashMap<String, String>()
    try {
        resolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == "module.prop") {
                        val text = zip.reader(Charsets.UTF_8).readText()
                        text.lineSequence()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains('=') }
                            .forEach { line ->
                                val idx = line.indexOf('=')
                                val k = line.substring(0, idx).trim()
                                val v = line.substring(idx + 1).trim().unquote()
                                if (k.isNotEmpty()) props[k] = v
                            }
                        return props
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "readModuleProp failed", t)
    }
    return null
}

private fun String.unquote(): String {
    if (length >= 2 && (first() == '"' && last() == '"' || first() == '\'' && last() == '\'')) {
        return substring(1, length - 1)
    }
    return this
}

/** 把 module.prop 变成 ksud `module list` 同款 JSON，UI 层无需改动 */
fun toyModuleListJson(): String {
    val array = JSONArray()
    toyModules.values.forEach { p ->
        array.put(
            org.json.JSONObject().apply {
                put("id", p["id"] ?: "unknown")
                put("name", p["name"] ?: p["id"] ?: "Unknown")
                put("author", p["author"] ?: "Unknown")
                put("version", p["version"] ?: "Unknown")
                put("versionCode", p["versionCode"]?.toIntOrNull() ?: 0)
                put("description", p["description"] ?: "")
                put("enabled", p["enabled"] != "false")
                put("update", false)
                put("remove", false)
                put("updateJson", p["updateJson"] ?: "")
                put("web", false)
                put("action", false)
                put("metamodule", p["metamodule"] == "1" || p["metamodule"] == "true")
                put("actionIcon", "")
                put("webuiIcon", "")
                put("preinit", "")
            }
        )
    }
    return array.toString()
}

fun listModules(): String = toyModuleListJson()

fun getModuleCount(): Int = toyModules.size

fun getSuperuserCount(): Int = Natives.getSuperuserCount()

/**
 * “安装”模块：只提取 module.prop 用于显示。
 * 同名 id 直接覆盖；解析不到 module.prop 时返回失败。
 */
fun flashModule(
    uri: Uri,
    onStdout: (String) -> Unit,
    onStderr: (String) -> Unit
): FlashResult {
    val props = readModuleProp(uri)
        ?: return FlashResult(1, "module.prop not found in this zip", false)
    val id = props["id"]
    if (id.isNullOrBlank()) {
        return FlashResult(1, "module.prop has no id", false)
    }
    props["enabled"] = toyModules[id]?.get("enabled") ?: "true"
    toyModules[id] = props
    Log.i(TAG, "toy: parsed module.prop of $id (${props["name"]})")
    onStdout("[toy] 仅读取 module.prop：$id，未安装任何文件")
    return FlashResult(0, "", true)
}

fun toggleModule(id: String, enable: Boolean): Boolean {
    val m = toyModules[id] ?: return false
    m["enabled"] = if (enable) "true" else "false"
    toyModules[id] = m
    return true
}

fun uninstallModule(id: String): Boolean {
    toyModules[id]?.let { it["enabled"] = "false" } ?: return false
    toyModules.remove(id)
    return true
}

fun undoUninstallModule(id: String): Boolean = toyModules.containsKey(id)

fun runModuleAction(
    moduleId: String,
    onStdout: (String) -> Unit,
    onStderr: (String) -> Unit
): FlashResult {
    Log.i(TAG, "toy: ignore module action of $moduleId")
    onStdout("[toy] 模块动作是空的")
    return FlashResult(0, "", false)
}

fun runOneshotScript(
    uri: Uri,
    onStdout: (String) -> Unit,
    onStderr: (String) -> Unit
): FlashResult {
    Log.i(TAG, "toy: ignore oneshot script $uri")
    onStdout("[toy] 脚本不会被执行")
    return FlashResult(0, "", false)
}

// ---------------- 内核刷写：全部空转 ----------------

fun restoreBoot(onStdout: (String) -> Unit, onStderr: (String) -> Unit): FlashResult {
    onStdout("[toy] 没有恢复任何东西")
    return FlashResult(0, "", false)
}

fun uninstallPermanently(onStdout: (String) -> Unit, onStderr: (String) -> Unit): FlashResult {
    onStdout("[toy] 没有卸载任何东西")
    return FlashResult(0, "", false)
}

fun installBoot(
    boot: Uri?, lkm: Any?, ota: Boolean, partition: String?,
    allowShell: Boolean, enableAdb: Boolean, backup: Boolean,
    onStdout: (String) -> Unit, onStderr: (String) -> Unit
): FlashResult {
    onStdout("[toy] 没有刷入任何镜像")
    return FlashResult(0, "", false)
}

fun downloadBoot(
    url: String, partition: String?, lkm: Any?,
    allowShell: Boolean, enableAdb: Boolean, backup: Boolean,
    onStdout: (String) -> Unit, onStderr: (String) -> Unit
): FlashResult {
    onStdout("[toy] 没有下载也没有刷入任何镜像")
    return FlashResult(0, "", false)
}

/** 仅用于安装页探测 URL，玩具版不探测 */
suspend fun probeRemoteBootPartitions(url: String): ProbeResult = ProbeResult(emptyList())

suspend fun getCurrentKmi(): String = "toy"

suspend fun getSupportedKmis(): List<String> = emptyList()

suspend fun isAbDevice(): Boolean = false

suspend fun getDefaultPartition(): String = "boot"

suspend fun getSlotSuffix(ota: Boolean): String = ""

suspend fun getAvailablePartitions(): List<String> = listOf("boot")

// ---------------- 模板：玩具版不支持 ----------------

fun listAppProfileTemplates(): List<String> = emptyList()

fun getAppProfileTemplate(id: String): String = ""

fun setAppProfileTemplate(id: String, template: String): Boolean = false

fun deleteAppProfileTemplate(id: String): Boolean = false

// ---------------- 日志：只写应用缓存目录 ----------------

fun getBugreportFile(context: Context): File {
    val dir = File(context.cacheDir, "bugreport").apply { mkdirs() }
    val f = File(dir, "toy_bugreport.txt")
    f.writeText(
        buildString {
            appendLine("KernelSU Manager — TOY BUILD")
            appendLine("toy build: no root access, no kernel, no modules on disk")
            appendLine("Natives.version = ${Natives.version}")
            appendLine("in-memory modules = ${toyModules.size}")
        }
    )
    f
}

}
