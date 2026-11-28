package me.weishu.kernelsu.ui

import android.app.Service
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import me.weishu.kernelsu.IKsuInterface
import rikka.parcelablelist.ParcelableListSlice

/**
 * TOY BUILD — 玩具版 KsuService。
 *
 * 普通 Service（同进程，无需 root）。直接用公开的 PackageManager API 枚举
 * 当前用户可见的**全部**应用（含第三方），配合 QUERY_ALL_PACKAGES 权限。
 * 不再反射隐藏的 getInstalledPackagesAsUser（普通应用调不通，会返回空列表）。
 */
class KsuService : Service() {

    companion object {
        private const val TAG = "KsuService"
    }

    override fun onBind(intent: Intent): IBinder = Stub()

    /** 公开 API：拿到完整安装列表（系统 + 第三方） */
    private fun installedPackages(flags: Int): List<PackageInfo> {
        val pm = packageManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(flags)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "getInstalledPackages failed", t)
            emptyList()
        }
    }

    /** 从实际拿到的包里推算用户 ID，保证 UI 的多用户筛选不会把应用过滤掉 */
    private fun aliveUserIds(packages: List<PackageInfo>): IntArray {
        val ids = packages.mapNotNull {
            it.applicationInfo?.uid?.let { uid -> uid / 100000 }
        }.distinct().sorted()
        return (ids.ifEmpty { listOf(0) }).toIntArray()
    }

    private inner class Stub : IKsuInterface.Stub() {
        override fun getPackages(flags: Int): ParcelableListSlice<PackageInfo> {
            val list = ArrayList(installedPackages(flags))
            Log.i(TAG, "getPackages: ${list.size} (include 3rd-party)")
            return ParcelableListSlice(list)
        }

        override fun getUserIds(): IntArray {
            val ids = aliveUserIds(installedPackages(0))
            Log.i(TAG, "getUserIds: ${ids.contentToString()}")
            return ids
        }
    }
}
