package com.vc68.permcenter

/**
 * 解析 `dumpsys appops` 的输出。
 *
 * 结构（Android 10 ~ 15 均一致）：
 *   Uid u0a553:
 *     ...
 *     hasForegroundWatchers=true
 *       COARSE_LOCATION: mode=foreground        <- uid 级设置
 *       ...
 *     Package com.tencent.mm:
 *       CAMERA (foreground):                    <- 包级设置
 *       GPS (allow / switch COARSE_LOCATION=foreground):
 *         null=[
 *           Access: ...
 *         ]
 */
object AppOpsParser {
    class Parsed {
        val pkgOps = HashMap<String, HashMap<String, OpState>>()
        val uidOps = HashMap<Int, HashMap<String, String>>()
    }

    private val RE_UID = Regex("^  Uid (\\S+):\\s*$")
    private val RE_PKG = Regex("^    Package (.+):\\s*$")
    private val RE_PKG_OP = Regex("^      ([A-Za-z0-9_]+) \\((.+)\\):\\s*$")
    private val RE_UID_OP = Regex("^      ([A-Za-z0-9_]+): mode=([a-z]+)\\s*$")

    fun parse(text: String): Parsed {
        val res = Parsed()
        var uid = -1
        var pkg: String? = null
        var inUidBody = false
        for (raw in text.lineSequence()) {
            val line = raw.trimEnd('\r')
            val mu = RE_UID.matchEntire(line)
            if (mu != null) {
                uid = parseUid(mu.groupValues[1])
                pkg = null
                inUidBody = false
                continue
            }
            if (uid == -1) continue
            val mp = RE_PKG.matchEntire(line)
            if (mp != null) {
                val name = mp.groupValues[1].trim()
                if (name.isNotEmpty() && name != "root") {
                    pkg = name
                    res.pkgOps.getOrPut(name) { HashMap() }
                } else {
                    pkg = null
                }
                inUidBody = false
                continue
            }
            if (!line.startsWith("      ") || line.startsWith("       ")) continue
            if (pkg != null) {
                val mo = RE_PKG_OP.matchEntire(line) ?: continue
                val op = mo.groupValues[1]
                val spec = mo.groupValues[2].trim()
                var mode = spec
                var swOp: String? = null
                var swMode: String? = null
                val idx = spec.indexOf(" / switch ")
                if (idx >= 0) {
                    mode = spec.substring(0, idx).trim()
                    val sw = spec.substring(idx + " / switch ".length).trim()
                    val eq = sw.indexOf('=')
                    if (eq > 0) {
                        swOp = sw.substring(0, eq).trim()
                        swMode = sw.substring(eq + 1).trim()
                    }
                }
                mode = normalizeMode(mode)
                if (mode.isNotEmpty()) {
                    res.pkgOps.getOrPut(pkg) { HashMap() }[op] = OpState(mode, swOp, swMode)
                }
            } else {
                val mo = RE_UID_OP.matchEntire(line) ?: continue
                res.uidOps.getOrPut(uid) { HashMap() }[mo.groupValues[1]] = mo.groupValues[2]
                inUidBody = true
            }
        }
        return res
    }

    private fun normalizeMode(m: String): String {
        val s = m.trim().lowercase()
        return when {
            s.startsWith("allow") -> "allow"
            s.startsWith("ignore") -> "ignore"
            s.startsWith("deny") -> "deny"
            s.startsWith("foreground") -> "foreground"
            s.startsWith("ask") -> "ask"
            s.startsWith("default") -> "default"
            s == "errored" -> "errored"
            else -> s
        }
    }

    /** "u0a553" -> 10553；"1000" -> 1000；非当前用户或隔离进程返回 -1 */
    private fun parseUid(token: String): Int {
        token.toIntOrNull()?.let { return it }
        val m = Regex("^u(\\d+)([ais])(\\d+)$").matchEntire(token) ?: return -1
        val user = m.groupValues[1].toIntOrNull() ?: return -1
        if (user != 0) return -1
        val appId = m.groupValues[3].toIntOrNull() ?: return -1
        return when (m.groupValues[2]) {
            "a" -> 10000 + appId
            "i" -> 90000 + appId
            else -> -1
        }
    }
}
