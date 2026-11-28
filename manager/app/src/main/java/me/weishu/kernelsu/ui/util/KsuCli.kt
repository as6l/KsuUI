@file:Suppress("UNUSED_PARAMETER", "unused")

package me.weishu.kernelsu.ui.util

import android.content.Context
import android.os.Parcelable
import android.net.Uri
import android.util.Log
import me.weishu.kernelsu.Natives
import me.weishu.kernelsu.ksuApp
import me.weishu.kernelsu.core.tasks.ProbeResult
import kotlinx.parcelize.Parcelize
import org.json.JSONArray
import java.io.File
import java.util.zip.ZipInputStream

/**
 * TOY BUILD — 玩具版 KsuCli。
 *
 * 这里不再有任何 root shell / ksud / libksud.so 调用，全部是空操作：
 *  - rootAvailable() 恒为 true（配合 Natives.isManager，主页永远显示“工作中”）
 *  - 安装模块：只从 ZIP 里读 module.prop，写到应用自己的
 *    filesDir/modules/<id>/module.prop，用于显示模块信息；不解压、不刷写、不碰 /data/adb
 */

private const val TAG = "KsuCli"

// ---------------- 模块：只把 module.prop 存到自己的数据目录 ----------------

/** 模块根目录：<filesDir>/modules/ */
private fun modulesRoot(): File = File(ksuApp.filesDir, "modules").apply { mkdirs() }

/** 防止 module.prop 里的 id 带路径分隔符 */
private fun safeId(id: String): String = id.replace(Regex("[^A-Za-z0-9._-]"), "_")

/**
 * 启用/卸载状态存在应用自己的 SharedPreferences 里。
 * 这样即使 modules/<id>/ 是外部 push 进来的（属主不是本应用、不可写），
 * 禁用与卸载也一定能生效。
 */
private fun statePrefs() = ksuApp.getSharedPreferences("toy_modules", Context.MODE_PRIVATE)

private fun stateKey(id: String): String = "mod_" + safeId(id)

private fun enabledOverride(id: String): Boolean? {
    val p = statePrefs()
    val k = "enabled_" + stateKey(id)
    return if (p.contains(k)) p.getBoolean(k, true) else null
}

private fun isRemoved(id: String): Boolean =
    statePrefs().getBoolean("removed_" + stateKey(id), false)

private fun moduleDir(id: String): File = File(modulesRoot(), safeId(id))

private fun modulePropFile(id: String): File = File(moduleDir(id), "module.prop")

/** 解析 module.prop 文本 */
private fun parsePropText(text: String): MutableMap<String, String> {
    val props = LinkedHashMap<String, String>()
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

/** 读已安装的模块 prop；不存在返回 null */
private fun readInstalledProps(id: String): MutableMap<String, String>? {
    val f = modulePropFile(id)
    if (!f.isFile) return null
    return try {
        parsePropText(f.readText(Charsets.UTF_8))
    } catch (t: Throwable) {
        Log.w(TAG, "read module.prop of $id failed", t)
        null
    }
}

/** 写回 module.prop（只保留键值，玩具版不需要注释/脚本） */
private fun writeInstalledProps(id: String, props: Map<String, String>) {
    val dir = moduleDir(id).apply { mkdirs() }
    val text = buildString {
        props.entries.forEach { (k, v) -> append(k).append('=').appendLine(v) }
    }
    File(dir, "module.prop").writeText(text, Charsets.UTF_8)
}

/** 当前有效模块 id（卸载的以 .removed 结尾，不显示） */
/** 所有含 module.prop 的目录（包括已标记卸载的，UI 靠 remove 字段显示撤销按钮） */
private fun allModuleIds(): List<String> =
    modulesRoot().listFiles { f ->
        f.isDirectory && !f.name.endsWith(".removed") && File(f, "module.prop").isFile
    }?.map { it.name }?.sorted() ?: emptyList()

private fun installedIds(): List<String> = allModuleIds().filter { !isRemoved(it) }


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
fun readModuleProp(uri: Uri): MutableMap<String, String>? {
    val resolver = ksuApp.contentResolver
    try {
        resolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == "module.prop") {
                        return parsePropText(zip.reader(Charsets.UTF_8).readText())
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
    allModuleIds().forEach { id ->
        val p = readInstalledProps(id) ?: return@forEach
        val removed = isRemoved(id)
        array.put(
            org.json.JSONObject().apply {
                put("id", id)
                put("name", p["name"] ?: p["id"] ?: id)
                put("author", p["author"] ?: "Unknown")
                put("version", p["version"] ?: "Unknown")
                put("versionCode", p["versionCode"]?.toIntOrNull() ?: 0)
                put("description", p["description"] ?: "")
                put("enabled", if (removed) false else (enabledOverride(id) ?: (p["enabled"] != "false")))
                put("update", false)
                put("remove", removed)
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

fun getModuleCount(): Int = installedIds().size

fun getSuperuserCount(): Int = Natives.getSuperuserCount()

/**
 * “安装”模块：从 ZIP 里只提取 module.prop，写到
 * <filesDir>/modules/<id>/module.prop，仅用于显示模块信息。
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
    // 同名 id 覆盖；保留原来的启用/禁用与卸载状态
    props["enabled"] = (enabledOverride(id)
        ?: (readInstalledProps(id)?.get("enabled") != "false")).toString()
    return try {
        writeInstalledProps(id, props)
        // 状态已落到 module.prop，清掉 overlay
        statePrefs().edit()
            .remove("enabled_" + stateKey(id))
            .remove("removed_" + stateKey(id))
            .apply()
        val path = modulePropFile(id).absolutePath
        Log.i(TAG, "toy: saved module.prop of $id to $path")
        onStdout("[toy] 已保存 module.prop 到：$path\n[toy] 未安装任何文件、未刷写")
        FlashResult(0, "", true)
    } catch (t: Throwable) {
        Log.w(TAG, "save module.prop failed", t)
        onStderr("[toy] 保存 module.prop 失败：${t.message}")
        FlashResult(1, t.message ?: "write failed", false)
    }
}

fun toggleModule(id: String, enable: Boolean): Boolean {
    // 目录不存在时仍允许写状态（兼容外部 push 的目录被删掉的情况），但先做存在性检查
    if (!moduleDir(id).isDirectory && !isRemoved(id)) return false
    statePrefs().edit().putBoolean("enabled_" + stateKey(id), enable).apply()
    Log.i(TAG, "toy: module $id enabled=$enable (state saved in app prefs)")
    return true
}

/** 卸载：只记一个状态，不动目录（避免外部 push 的目录不可写） */
fun uninstallModule(id: String): Boolean {
    if (!moduleDir(id).isDirectory) return false
    statePrefs().edit().putBoolean("removed_" + stateKey(id), true).apply()
    Log.i(TAG, "toy: module $id marked removed")
    return true
}

/** 撤销卸载 */
fun undoUninstallModule(id: String): Boolean {
    statePrefs().edit().putBoolean("removed_" + stateKey(id), false).apply()
    return true
}

fun runModuleAction(
    moduleId: String,
    onStdout: (String) -> Unit,
    onStderr: (String) -> Unit
): Boolean {
    Log.i(TAG, "toy: ignore module action of $moduleId")
    onStdout("[toy] 模块动作是空的")
    return true
}

fun runOneshotScript(
    command: String,
    onStdout: (String) -> Unit,
    onStderr: (String) -> Unit
): Int {
    Log.i(TAG, "toy: ignore oneshot script: $command")
    onStdout("[toy] 脚本不会被执行")
    return 0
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
suspend fun probeRemoteBootPartitions(url: String): ProbeResult = ProbeResult(emptyList(), null)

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

/** TOY BUILD: 不安装 libksud.so */
fun install() {
    Log.i(TAG, "toy: ignore install()")
}

fun hasMagisk(): Boolean = false

fun getSepolicy(pkg: String): String = ""

fun setSepolicy(pkg: String, rules: String): Boolean = true

fun isSepolicyValid(rules: String?): Boolean = true

/** 玩具版刷写结果（与原版同签名，UI 层无需改动） */
data class FlashResult(val code: Int, val err: String, val showReboot: Boolean)

/** 安装页需要的 LKM 选择类型（玩具版不刷入，仅用于 UI 状态） */
sealed class LkmSelection : Parcelable {
    @Parcelize
    data class LkmUri(val uri: Uri) : LkmSelection()

    @Parcelize
    data class KmiString(val value: String) : LkmSelection()

    @Parcelize
    data object KmiNone : LkmSelection()
}

/** TOY BUILD: 不重启设备 */
fun reboot(reason: String = "") {
    Log.i(TAG, "toy: ignore reboot($reason)")
}

/** 取 content:// 的显示文件名（玩具版仅用于 UI 展示） */
fun Uri.getFileName(context: Context): String? {
    return try {
        context.contentResolver.query(
            this, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { c ->
            val i = c.getColumnIndexOrThrow(android.provider.OpenableColumns.DISPLAY_NAME)
            if (c.moveToFirst()) c.getString(i) else null
        }
    } catch (_: Throwable) {
        lastPathSegment
    }
}
