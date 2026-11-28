package me.weishu.kernelsu.ui.util

/**
 * TOY BUILD — SELinux 状态固定模拟为「严格执行 (Enforcing)」。
 * 不执行 getenforce、不依赖任何 root / shell。
 */
fun getSELinuxStatusRaw(): String = "Enforcing"
