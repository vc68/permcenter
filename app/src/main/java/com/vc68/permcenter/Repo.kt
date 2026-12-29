package com.vc68.permcenter

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import java.text.Collator
import java.util.Locale

object Repo {
    val sdk: Int = Build.VERSION.SDK_INT

    @Volatile
    var apps: List<AppEntry> = emptyList()
        private set

    @Volatile
    var loaded: Boolean = false
        private set

    @Volatile
    var lastError: String? = null
        private set

    @Volatile
    private var uidModes: Map<Int, Map<String, String>> = emptyMap()

    @Volatile
    private var pkgModes: Map<String, Map<String, OpState>> = emptyMap()

    private lateinit var app: Application
    private val collator: Collator = Collator.getInstance(Locale.CHINA)

    private val iconCache = object : LruCache<String, Drawable>(10 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Drawable): Int {
            val bmp = (value as? android.graphics.drawable.BitmapDrawable)?.bitmap
            return bmp?.allocationByteCount ?: 2048
        }
    }

    fun init(ctx: Context) {
        if (!::app.isInitialized) {
            app = ctx.applicationContext as Application
            Log.init(app)
        }
    }

    fun icon(pkg: String): Drawable? {
        iconCache.get(pkg)?.let { return it }
        return try {
            val d = app.packageManager.getApplicationIcon(pkg)
            iconCache.put(pkg, d)
            d
        } catch (t: Throwable) {
            null
        }
    }

    fun find(pkg: String): AppEntry? = apps.firstOrNull { it.pkg == pkg }

    private fun mergeOps(pkg: String, uid: Int): Map<String, OpState> {
        val merged = HashMap<String, OpState>()
        uidModes[uid]?.forEach { (op, mode) ->
            if (mode != "default") merged[op] = OpState(mode)
        }
        pkgModes[pkg]?.forEach { (op, st) ->
            if (st.isModified) merged[op] = st
        }
        return merged
    }

    /** 阻塞调用：读取 dumpsys appops + 枚举已安装应用。返回是否成功。 */
    fun loadAll(): Boolean {
        val t0 = System.currentTimeMillis()
        lastError = null
        Log.i("Repo", "loadAll start (sdk=${sdk} backend=${ShizukuUtil.backendLabel()})")
        val r = ShizukuUtil.exec("dumpsys appops", 60)
        if (r.out.isBlank()) {
            lastError = "读取 AppOps 状态失败：${r.errorText()}"
            Log.e("Repo", "loadAll failed: $lastError")
            return false
        }
        val parsed = AppOpsParser.parse(r.out)
        uidModes = parsed.uidOps
        pkgModes = parsed.pkgOps
        Log.i("Repo", "parsed dumpsys: lines=${r.out.count { it == '\n' }} pkgOps=${parsed.pkgOps.size} uidOps=${parsed.uidOps.size}")

        val pm = app.packageManager
        val pkgs: List<PackageInfo> = try {
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        } catch (t: Throwable) {
            Log.e("Repo", "getInstalledPackages failed: $t")
            emptyList()
        }
        if (pkgs.isEmpty()) Log.w("Repo", "getInstalledPackages 返回 0 个包（QUERY_ALL_PACKAGES 未生效？）")
        val list = ArrayList<AppEntry>(pkgs.size)
        for (p in pkgs) {
            val ai = p.applicationInfo ?: continue
            val pkg = p.packageName
            try {
                val label = ai.loadLabel(pm).toString().ifBlank { pkg }
                val isSystem = (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                val requested = p.requestedPermissions?.filterNotNull()?.distinct() ?: emptyList()
                val runtime = ArrayList<RuntimePerm>()
                for (perm in requested) {
                    if (!perm.startsWith("android.permission.")) continue
                    val info = try {
                        pm.getPermissionInfo(perm, 0)
                    } catch (t: Throwable) {
                        null
                    } ?: continue
                    if ((info.protectionLevel and PermissionInfo.PROTECTION_MASK_BASE) == PermissionInfo.PROTECTION_DANGEROUS) {
                        val plabel = try {
                            info.loadLabel(pm).toString()
                        } catch (t: Throwable) {
                            perm
                        }
                        val granted = try {
                            pm.checkPermission(perm, pkg) == PackageManager.PERMISSION_GRANTED
                        } catch (t: Throwable) {
                            false
                        }
                        runtime.add(RuntimePerm(perm, plabel.ifBlank { perm }, granted))
                    }
                }
                runtime.sortWith(compareBy(collator) { it.label })
                list.add(
                    AppEntry(
                        pkg = pkg,
                        uid = ai.uid,
                        label = label,
                        versionName = p.versionName ?: "",
                        isSystem = isSystem,
                        enabled = ai.enabled,
                        requestedPerms = requested,
                        runtimePerms = runtime,
                        ops = mergeOps(pkg, ai.uid)
                    )
                )
            } catch (t: Throwable) {
                // 跳过异常应用
            }
        }
        list.sortWith(compareBy<AppEntry> { it.isSystem }.thenBy(collator) { it.label })
        apps = list
        loaded = true
        val modified = list.count { it.modifiedCount > 0 }
        Log.i("Repo", "loadAll done in ${System.currentTimeMillis() - t0}ms apps=${list.size} modifiedApps=$modified")
        return true
    }

    /** 只重新读取 AppOps 状态并合并到现有应用列表（用于修改后同步）。 */
    fun refreshOps(): Boolean {
        val r = ShizukuUtil.exec("dumpsys appops", 60)
        if (r.out.isBlank()) {
            Log.w("Repo", "refreshOps: empty dumpsys output")
            return false
        }
        val parsed = AppOpsParser.parse(r.out)
        uidModes = parsed.uidOps
        pkgModes = parsed.pkgOps
        apps = apps.map { it.copy(ops = mergeOps(it.pkg, it.uid)) }
        return true
    }

    /** 重新检查某个应用的运行时权限授予状态。 */
    fun refreshRuntimePerms(pkg: String): AppEntry? {
        val entry = find(pkg) ?: return null
        val pm = app.packageManager
        val runtime = entry.runtimePerms.map {
            val granted = try {
                pm.checkPermission(it.name, pkg) == PackageManager.PERMISSION_GRANTED
            } catch (t: Throwable) {
                it.granted
            }
            it.copy(granted = granted)
        }
        val updated = entry.copy(runtimePerms = runtime)
        apps = apps.map { if (it.pkg == pkg) updated else it }
        return updated
    }

    /** AppOpsService 默认延迟约 30 分钟才把内存中的修改写入 /data/system/appops.xml，这里强制立即落盘，重启/断电也不丢。 */
    fun flushAppOps() {
        try {
            ShizukuUtil.exec("appops write-settings", 20)
        } catch (_: Throwable) {
        }
    }

    fun setOp(pkg: String, op: String, mode: String): ShizukuUtil.ExecResult {
        Log.i("Repo", "setOp pkg=$pkg op=$op mode=$mode")
        val r = ShizukuUtil.exec("appops set $pkg $op $mode", 20)
        if (r.ok && !r.err.contains("Exception") && !r.out.contains("Exception")) {
            flushAppOps()
            // 先本地更新，随后由调用方 refreshOps 校验
            val entry = find(pkg)
            if (entry != null) {
                val m = HashMap(entry.ops)
                if (mode == "default") m.remove(op) else m[op] = OpState(mode)
                val updated = entry.copy(ops = m)
                apps = apps.map { if (it.pkg == pkg) updated else it }
            }
            return r
        }
        Log.w("Repo", "setOp failed pkg=$pkg op=$op mode=$mode code=${r.code} err=${r.err.take(300)}")
        return ShizukuUtil.ExecResult(if (r.code == 0) 1 else r.code, r.out, r.err.ifBlank { r.out })
    }

    fun setRuntimePerm(pkg: String, perm: String, grant: Boolean): ShizukuUtil.ExecResult {
        Log.i("Repo", "setRuntimePerm pkg=$pkg perm=$perm grant=$grant")
        val verb = if (grant) "grant" else "revoke"
        val r = ShizukuUtil.exec("pm $verb --user 0 $pkg $perm", 20)
        if (r.ok && !r.err.contains("Exception") && !r.out.contains("Exception")) {
            flushAppOps()
            return r
        }
        Log.w("Repo", "setRuntimePerm failed pkg=$pkg perm=$perm grant=$grant code=${r.code} err=${r.err.take(400)}")
        return ShizukuUtil.ExecResult(if (r.code == 0) 1 else r.code, r.out, r.err.ifBlank { r.out })
    }

    fun forceStop(pkg: String): ShizukuUtil.ExecResult = ShizukuUtil.exec("am force-stop $pkg", 20)

    fun resetAppOps(pkg: String): ShizukuUtil.ExecResult {
        val r = ShizukuUtil.exec("appops reset $pkg", 20)
        if (r.ok) flushAppOps()
        return r
    }

    private val permLabelCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun permissionLabel(perm: String): String {
        permLabelCache[perm]?.let { return it }
        val label = try {
            app.packageManager.getPermissionInfo(perm, 0).loadLabel(app.packageManager).toString().ifBlank { perm }
        } catch (t: Throwable) {
            perm
        }
        permLabelCache[perm] = label
        return label
    }
}
