package com.vc68.permcenter

/** 单个 op 的状态（来自 dumpsys appops）。mode 取值：allow / ignore / deny / foreground / ask / default 等。 */
data class OpState(val mode: String, val switchOp: String? = null, val switchMode: String? = null) {
    val isModified: Boolean get() = mode.isNotEmpty() && mode != "default"
    val isDenied: Boolean get() = mode == "ignore" || mode == "deny"
}

data class RuntimePerm(val name: String, val label: String, val granted: Boolean)

data class AppEntry(
    val pkg: String,
    val uid: Int,
    val label: String,
    val versionName: String,
    val isSystem: Boolean,
    val enabled: Boolean,
    val requestedPerms: List<String>,
    val runtimePerms: List<RuntimePerm>,
    /** 只包含非默认（已显式设置）的 op，已把 uid 级设置合并进来；与系统默认模式等价的模式已归一为默认 */
    val ops: Map<String, OpState>,
    /** 系统 dumpsys 里该应用实际有记录的 op（含默认模式但有访问/拒绝历史、或残留显式 default 覆盖的），用于详情页展示 */
    val presentOps: Set<String> = emptySet()
) {
    val modifiedOps: List<Pair<String, OpState>> get() = ops.entries.filter { it.value.isModified }.map { it.key to it.value }
    val modifiedCount: Int get() = ops.count { it.value.isModified }
    val deniedCount: Int get() = ops.count { it.value.isDenied }
    fun requests(meta: OpMeta): Boolean = meta.perm != null && meta.perm in requestedPerms
}

data class ModeOption(val label: String, val mode: String, val desc: String)
