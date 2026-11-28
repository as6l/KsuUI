package me.weishu.kernelsu.ui.util

/**
 * TOY BUILD — 用普通进程读 getenforce，不依赖 libsu。
 */
fun getSELinuxStatusRaw(): String {
    return try {
        val process = ProcessBuilder("getenforce").redirectErrorStream(true).start()
        val out = process.inputStream.bufferedReader().use { it.readText() }.trim()
        process.waitFor()
        when (out) {
            "Enforcing", "Permissive", "Disabled" -> out
            else -> "Unknown"
        }
    } catch (_: Throwable) {
        "Unknown"
    }
}
