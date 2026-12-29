package com.vc68.permcenter

import android.content.Context
import android.content.pm.PermissionInfo
import androidx.core.content.ContextCompat

object Ui {
    fun modeLabel(mode: String?): String = when (mode ?: "default") {
        "allow" -> "允许"
        "foreground" -> "仅前台"
        "ignore" -> "忽略"
        "deny" -> "拒绝"
        "ask" -> "每次询问"
        "default" -> "默认"
        "errored" -> "出错"
        else -> mode ?: "默认"
    }

    fun modeColor(ctx: Context, mode: String?): Int = ContextCompat.getColor(
        ctx, when (mode) {
            "allow" -> R.color.mode_allow
            "foreground" -> R.color.mode_foreground
            "ignore" -> R.color.mode_ignore
            "deny" -> R.color.mode_deny
            "ask" -> R.color.mode_ask
            else -> R.color.mode_default
        }
    )

    fun isRuntimeOp(ctx: Context, meta: OpMeta): Boolean {
        val p = meta.perm ?: return false
        return try {
            val info = ctx.packageManager.getPermissionInfo(p, 0)
            (info.protectionLevel and PermissionInfo.PROTECTION_MASK_BASE) == PermissionInfo.PROTECTION_DANGEROUS
        } catch (t: Throwable) {
            false
        }
    }

    fun optionsFor(ctx: Context, meta: OpMeta, current: String?): List<ModeOption> {
        val list = ArrayList<ModeOption>()
        list.add(ModeOption("默认（跟随系统）", "default", "清除手动设置"))
        list.add(ModeOption("允许", "allow", "始终允许"))
        list.add(ModeOption("仅在使用应用时允许", "foreground", "只有应用在前台时才允许"))
        if (isRuntimeOp(ctx, meta)) {
            list.add(ModeOption("忽略", "ignore", "按拒绝处理：应用得到空数据或操作不执行"))
        } else {
            list.add(ModeOption("忽略", "ignore", "应用得到空数据或操作不执行（不会崩溃）"))
            list.add(ModeOption("拒绝", "deny", "直接拒绝，应用可能因此崩溃"))
        }
        if (current == "ask") {
            list.add(ModeOption("每次都询问", "ask", "保留系统的每次询问行为"))
        }
        return list
    }

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()
}
