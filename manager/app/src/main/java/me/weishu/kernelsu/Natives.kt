@file:Suppress("unused")

package me.weishu.kernelsu

import android.os.Parcelable
import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.Serializable
import me.weishu.kernelsu.Natives.Profile.RootProfileFlag

/**
 * TOY BUILD — 玩具版 Natives。
 *
 * 这里的所有方法都是假的：没有任何 JNI、不加载 libkernelsu.so、不跟内核通信。
 * 状态全部放在内存里，退出进程就清零。
 *
 * 约定：
 *  - 管理器“永远显示工作中”（isManager / rootAvailable 恒为 true）
 *  - 超级用户“授权”只是记一下，不会真的给任何进程 root
 *  - 模块安装只解析 module.prop 用于展示，不解压、不写入、不挂载
 */
object Natives {
    // minimal supported kernel version（玩具版不校验）
    const val MINIMAL_SUPPORTED_KERNEL = 32513

    const val KERNEL_SU_DOMAIN = "u:r:ksu:s0"

    const val ROOT_UID = 0
    const val ROOT_GID = 0

    /** 玩具版固定对外报告的“内核版本” */
    private const val TOY_KERNEL_VERSION = 32513

    private const val NON_ROOT_DEFAULT_PROFILE_KEY = "$"
    private const val NOBODY_UID = 9999

    /** 内存中的 profile 表：profileKey -> Profile */
    private val profiles = LinkedHashMap<String, Profile>()

    init {
        // 预置 root / non-root 默认 profile
        profiles[Profile.ROOT_PROFILE_KEY] = Profile(Profile.ROOT_PROFILE_KEY, ROOT_UID, allowSu = true)
        profiles[NON_ROOT_DEFAULT_PROFILE_KEY] = Profile(NON_ROOT_DEFAULT_PROFILE_KEY, NOBODY_UID)
    }

    // ---- 状态：永远“工作中” ----

    val version: Int
        get() = TOY_KERNEL_VERSION

    val isSafeMode: Boolean
        get() = false

    val isLkmMode: Boolean
        get() = true

    val isLkmBundled: Boolean
        get() = true

    val isLateLoadMode: Boolean
        get() = false

    /** 始终认为自己是 Manager，UI 才会显示“工作中” */
    val isManager: Boolean
        get() = true

    val isPrBuild: Boolean
        get() = false

    val kernelUAPIVersion: Int
        get() = TOY_KERNEL_VERSION

    val managerUAPIVersion: Int
        get() = TOY_KERNEL_VERSION

    fun uidShouldUmount(uid: Int): Boolean = false

    /**
     * 取 profile。key 通常是包名；玩具版里没见过 key 就返回一个默认 profile，
     * 并且**不会**写回表里（只有用户点“授权”才会写）。
     */
    fun getAppProfile(key: String?, uid: Int): Profile {
        if (key.isNullOrEmpty()) return Profile("", uid)
        return profiles[key] ?: Profile(key, uid)
    }

    /** “授权”：只改内存里的显示状态，没有任何实际效果 */
    fun setAppProfile(profile: Profile?): Boolean {
        val p = profile ?: return false
        if (p.name.isEmpty()) return false
        if (p.allowSu) {
            profiles[p.name] = p.copy()
        } else {
            // 撤销授权：移除自定义项，回到默认
            profiles.remove(p.name)
        }
        return true
    }

    fun isSuEnabled(): Boolean = true
    fun setSuEnabled(enabled: Boolean): Boolean = true

    fun isKernelUmountEnabled(): Boolean = true
    fun setKernelUmountEnabled(enabled: Boolean): Boolean = true

    fun isSelinuxHideEnabled(): Boolean = true
    fun setSelinuxHideEnabled(enabled: Boolean): Int = 0

    fun getUserName(uid: Int): String? = null

    fun getSuperuserCount(): Int = profiles.values.count { it.allowSu && it.name != Profile.ROOT_PROFILE_KEY }

    /** 玩具版：只要跑起来就是全功能（假） */
    fun isFullFeatured(): Boolean = true

    /** 测试/调试用：清空所有“授权” */
    fun toyClearProfiles() {
        profiles.clear()
        profiles[Profile.ROOT_PROFILE_KEY] = Profile(Profile.ROOT_PROFILE_KEY, ROOT_UID, allowSu = true)
        profiles[NON_ROOT_DEFAULT_PROFILE_KEY] = Profile(NON_ROOT_DEFAULT_PROFILE_KEY, NOBODY_UID)
    }

    fun setDefaultUmountModules(umountModules: Boolean): Boolean {
        val current = getAppProfile(NON_ROOT_DEFAULT_PROFILE_KEY, NOBODY_UID)
        return setAppProfile(current.copy(umountModules = umountModules))
    }

    fun isDefaultUmountModules(): Boolean =
        getAppProfile(NON_ROOT_DEFAULT_PROFILE_KEY, NOBODY_UID).umountModules

    @Keep
    @Immutable
    @Parcelize
    @Serializable
    data class Profile(
        // and there is a default profile for root and non-root
        val name: String,
        // current uid for the package
        val currentUid: Int = 0,

        // if this is true, UI 会显示“已授权”（玩具版没有实际 root）
        val allowSu: Boolean = false,

        // these are used for root profile
        val rootUseDefault: Boolean = true,
        val rootTemplate: String? = null,
        val uid: Int = ROOT_UID,
        val gid: Int = ROOT_GID,
        val groups: List<Int> = mutableListOf(),
        val capabilities: List<Int> = mutableListOf(),
        val context: String = KERNEL_SU_DOMAIN,
        val namespace: Int = Namespace.INHERITED.ordinal,

        val nonRootUseDefault: Boolean = true,
        val umountModules: Boolean = true,
        var rules: String = "",

        val flags: Long = FLAG_KSU_NO_NEW_PRIVS,
    ) : Parcelable {
        @Keep
        enum class RootProfileFlag(val display: String, val desc: Int) {
            NO_NEW_PRIVS(
                "NO_NEW_PRIVS",
                R.string.profile_flags_desc_no_new_privs
            )
        }

        enum class Namespace {
            INHERITED,
            GLOBAL,
            INDIVIDUAL,
        }

        constructor() : this("")

        companion object {
            const val ROOT_PROFILE_KEY = "\$root"
        }
    }

    const val FLAG_KSU_NO_NEW_PRIVS = 1L
}

fun List<Natives.Profile.RootProfileFlag>.toRawFlags(): Long =
    fold(0L) { acc, flag -> acc.or(1L.shl(flag.ordinal)) }

fun List<Natives.Profile.RootProfileFlag>.toOrdinalList(): List<Int> =
    map { it.ordinal }

fun Long.toRootProfileFlags(): List<Natives.Profile.RootProfileFlag> =
    Natives.Profile.RootProfileFlag.entries.filter { 1L.shl(it.ordinal).and(this) != 0L }.toList()
