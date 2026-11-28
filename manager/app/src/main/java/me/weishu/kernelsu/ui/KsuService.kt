package me.weishu.kernelsu.ui

import android.app.Service
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.UserManager
import android.util.Log
import me.weishu.kernelsu.IKsuInterface
import rikka.parcelablelist.ParcelableListSlice

/**
 * TOY BUILD — 玩具版 KsuService。
 *
 * 原版继承 libsu 的 RootService（以 root 身份跑在 :root 进程里，给 SuperUser 页提供跨用户应用列表）。
 * 玩具版不需要 root，改成普通 Service，在同一进程里用 PackageManager 枚举应用。
 * 对外接口签名与原 IKsuInterface.aidl 完全一致（getPackages / getUserIds）。
 */
class KsuService : Service() {

    companion object {
        private const val TAG = "KsuService"
    }

    override fun onBind(intent: Intent): IBinder = Stub()

    private fun getAllUserIds(): IntArray {
        val um = getSystemService(USER_SERVICE) as? UserManager ?: return intArrayOf(0)
        try {
            val method = um.javaClass.getMethod("getAliveUsers")
            val users = method.invoke(um) as List<*>
            return users.mapNotNull { user ->
                user?.javaClass?.getField("id")?.getInt(user)
            }.ifEmpty { listOf(0) }.toIntArray()
        } catch (e: Exception) {
            Log.e(TAG, "getAliveUsers failed", e)
            return intArrayOf(0)
        }
    }

    private fun getInstalledPackagesAll(flags: Int): ArrayList<PackageInfo> {
        val packages = ArrayList<PackageInfo>()
        for (userId in getAllUserIds()) {
            packages += getInstalledPackagesAsUser(flags, userId)
        }
        return packages
    }

    private fun getInstalledPackagesAsUser(flags: Int, userId: Int): List<PackageInfo> {
        return try {
            val pm: PackageManager = packageManager
            val method = pm.javaClass.getDeclaredMethod(
                "getInstalledPackagesAsUser",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )
            @Suppress("UNCHECKED_CAST")
            method.invoke(pm, flags, userId) as List<PackageInfo>
        } catch (e: Throwable) {
            Log.e(TAG, "getInstalledPackagesAsUser($userId) err", e)
            ArrayList()
        }
    }

    private inner class Stub : IKsuInterface.Stub() {
        override fun getPackages(flags: Int): ParcelableListSlice<PackageInfo> {
            val list = getInstalledPackagesAll(flags)
            Log.i(TAG, "getPackages: ${list.size}")
            return ParcelableListSlice(list)
        }

        override fun getUserIds(): IntArray {
            val ids = getAllUserIds()
            Log.i(TAG, "getUserIds: ${ids.contentToString()}")
            return ids
        }
    }
}
