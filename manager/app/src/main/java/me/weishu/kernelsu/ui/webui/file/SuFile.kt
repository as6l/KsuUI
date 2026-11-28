package me.weishu.kernelsu.ui.webui.file

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.io.InputStream
import java.io.OutputStream

/**
 * TOY BUILD — libsu SuFile 的替代品。
 *
 * WebUI 的 JS 文件 API 会用到这些类；玩具版只操作**应用自己的沙盒目录**，
 * 不需要 root，也碰不到 /data/adb/modules 等真实路径（沙盒里不存在，调用会失败返回）。
 * 只实现了项目里实际用到的方法。
 */
open class SuFile : File {

    constructor(path: String) : super(path)
    constructor(parent: String?, child: String) : super(parent, child)
    constructor(parent: File?, child: String) : super(parent, child)

    fun createNewSymlink(target: String): Boolean = false
    fun createNewLink(existing: String): Boolean = false
    fun deleteRecursive(): Boolean = deleteRecursively()
    fun clear(): Boolean = false
    override fun setReadOnly(): Boolean = false
    val isBlock: Boolean get() = false
    val isCharacter: Boolean get() = false
    val isSymlink: Boolean get() = false

    fun newInputStream(): InputStream = inputStream()
    fun newOutputStream(append: Boolean): OutputStream = FileOutputStream(this, append)

    companion object {
        @JvmStatic
        fun open(path: String): FileInputStream = FileInputStream(path)
    }
}

/** 随机读写，API 贴合 libsu 的 SuRandomAccessFile */
open class SuRandomAccessFile(path: String, mode: String) : RandomAccessFile(File(path), mode) {
    companion object {
        @JvmStatic
        fun open(path: String, mode: String): SuRandomAccessFile = SuRandomAccessFile(path, mode)
    }
}

open class SuFileInputStream(path: String) : FileInputStream(path) {
    companion object {
        @JvmStatic
        fun open(path: String): SuFileInputStream = SuFileInputStream(path)
    }
}

open class SuFileOutputStream(file: File, append: Boolean) : FileOutputStream(file, append) {
    companion object {
        @JvmStatic
        fun open(file: File, append: Boolean): SuFileOutputStream = SuFileOutputStream(file, append)
    }
}
