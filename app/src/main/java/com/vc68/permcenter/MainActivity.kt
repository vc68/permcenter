package com.vc68.permcenter

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {

    companion object {
        private const val REQ_SHIZUKU = 1001
    }

    private lateinit var toolbar: MaterialToolbar
    private lateinit var cardBanner: View
    private lateinit var tvBannerTitle: TextView
    private lateinit var tvBannerDesc: TextView
    private lateinit var btnBanner: MaterialButton
    private lateinit var btnRoot: MaterialButton
    private lateinit var etSearch: EditText
    private lateinit var chipSystem: Chip
    private lateinit var chipModified: Chip
    private lateinit var chipDenied: Chip
    private lateinit var tvStatus: TextView
    private lateinit var rvApps: RecyclerView
    private lateinit var progress: ProgressBar
    private lateinit var tvEmpty: TextView
    private lateinit var layoutOpResults: View
    private lateinit var tvOpResultsTitle: TextView
    private lateinit var opResultsContainer: LinearLayout
    private lateinit var adapter: AppListAdapter

    private var loading = false
    private var showSystem = false
    private var onlyModified = false
    private var onlyDenied = false
    private var query = ""

    private var lastBannerState = ""
    private val binderReceived = Shizuku.OnBinderReceivedListener {
        runOnUiThread {
            Log.i("Shizuku", "binder received")
            refreshBanner()
            maybeLoad()
        }
    }
    private val binderDead = Shizuku.OnBinderDeadListener {
        runOnUiThread {
            Log.w("Shizuku", "binder dead")
            refreshBanner()
        }
    }
    private val permResult = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        runOnUiThread {
            Log.i("Shizuku", "permission result requestCode=$requestCode grantResult=$grantResult")
            refreshBanner()
            if (grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                startLoad(false)
            } else {
                Toast.makeText(this, "Shizuku 授权被拒绝", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repo.init(this)
        setContentView(R.layout.activity_main)

        toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        cardBanner = findViewById(R.id.cardBanner)
        tvBannerTitle = findViewById(R.id.tvBannerTitle)
        tvBannerDesc = findViewById(R.id.tvBannerDesc)
        btnBanner = findViewById(R.id.btnBanner)
        btnRoot = findViewById(R.id.btnRoot)
        etSearch = findViewById(R.id.etSearch)
        chipSystem = findViewById(R.id.chipSystem)
        chipModified = findViewById(R.id.chipModified)
        chipDenied = findViewById(R.id.chipDenied)
        tvStatus = findViewById(R.id.tvStatus)
        rvApps = findViewById(R.id.rvApps)
        progress = findViewById(R.id.progress)
        tvEmpty = findViewById(R.id.tvEmpty)
        layoutOpResults = findViewById(R.id.layoutOpResults)
        tvOpResultsTitle = findViewById(R.id.tvOpResultsTitle)
        opResultsContainer = findViewById(R.id.opResultsContainer)

        adapter = AppListAdapter { entry ->
            startActivity(Intent(this, AppDetailActivity::class.java).putExtra("pkg", entry.pkg))
        }
        rvApps.layoutManager = LinearLayoutManager(this)
        rvApps.adapter = adapter

        btnBanner.setOnClickListener {
            Log.i("Main", "banner button clicked (banner=${tvBannerTitle.text})")
            if (!ShizukuUtil.isBinderAlive()) {
                refreshBanner()
                maybeLoad()
            } else if (!ShizukuUtil.hasPermission()) {
                ShizukuUtil.requestPermission(REQ_SHIZUKU)
            }
        }

        btnRoot.setOnClickListener {
            Log.i("Root", "user clicked 用 Root 授权")
            btnRoot.isEnabled = false
            Thread {
                val ok = RootUtil.probe(this)
                runOnUiThread {
                    btnRoot.isEnabled = true
                    refreshBanner()
                    if (ok) {
                        Toast.makeText(this, "已获得 Root 权限", Toast.LENGTH_SHORT).show()
                        startLoad(false)
                    } else {
                        Toast.makeText(this, "未获得 Root 权限（弹窗被拒绝或设备没有 root）", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                applyFilter()
            }
        })

        chipSystem.setOnCheckedChangeListener { _, checked -> showSystem = checked; applyFilter() }
        chipModified.setOnCheckedChangeListener { _, checked -> onlyModified = checked; applyFilter() }
        chipDenied.setOnCheckedChangeListener { _, checked -> onlyDenied = checked; applyFilter() }

        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceived)
            Shizuku.addBinderDeadListener(binderDead)
            Shizuku.addRequestPermissionResultListener(permResult)
        } catch (_: Throwable) {
        }

        refreshBanner()
        maybeLoad()
        autoRequestRoot()
    }

    override fun onResume() {
        super.onResume()
        refreshBanner()
        maybeLoad()
        if (Repo.loaded) applyFilter()
    }

    override fun onDestroy() {
        try {
            Shizuku.removeBinderReceivedListener(binderReceived)
            Shizuku.removeBinderDeadListener(binderDead)
            Shizuku.removeRequestPermissionResultListener(permResult)
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }

    private fun refreshBanner() {
        val alive = ShizukuUtil.isBinderAlive()
        val granted = ShizukuUtil.hasPermission()
        if (granted) {
            cardBanner.visibility = View.GONE
            logBannerState("ready-shizuku")
        } else if (RootUtil.available) {
            cardBanner.visibility = View.GONE
            logBannerState("ready-root")
        } else if (!alive) {
            cardBanner.visibility = View.VISIBLE
            tvBannerTitle.text = "Shizuku 服务未运行"
            tvBannerDesc.text = "权限中心需要 Shizuku 或 Root 才能执行权限操作。请先启动 Shizuku，或点「用 Root 授权」直接以 root 身份执行。"
            btnBanner.text = "重试"
            btnRoot.visibility = View.VISIBLE
            logBannerState("dead")
        } else {
            cardBanner.visibility = View.VISIBLE
            tvBannerTitle.text = "需要 Shizuku 授权"
            tvBannerDesc.text = "点「授权」并在 Shizuku 弹窗中允许；如果设备已 Root，也可以点「用 Root 授权」直接以 root 身份执行。"
            btnBanner.text = "授权"
            btnRoot.visibility = View.VISIBLE
            logBannerState("no-permission")
        }
    }

    private fun logBannerState(state: String) {
        if (state != lastBannerState) {
            lastBannerState = state
            Log.i("Shizuku", "state=$state serverUid=${ShizukuUtil.serverUid()}")
        }
    }

    private fun maybeLoad() {
        if (ShizukuUtil.canExec() && !Repo.loaded && !loading) startLoad(false)
    }

    private fun startLoad(force: Boolean) {
        if (loading) return
        if (!ShizukuUtil.canExec()) {
            refreshBanner()
            return
        }
        if (!force && Repo.loaded) {
            applyFilter()
            return
        }
        loading = true
        progress.visibility = View.VISIBLE
        tvEmpty.visibility = View.GONE
        Log.i("Main", "startLoad force=$force")
        Thread {
            val ok = Repo.loadAll()
            runOnUiThread {
                loading = false
                progress.visibility = View.GONE
                if (ok) {
                    applyFilter()
                } else {
                    tvStatus.text = Repo.lastError ?: "加载失败"
                    Toast.makeText(this, Repo.lastError ?: "加载失败", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun applyFilter() {
        if (!Repo.loaded) return
        val all = Repo.apps
        val q = query.trim().lowercase()
        val filtered = all.filter { e ->
            (!e.isSystem || showSystem) &&
                (!onlyModified || e.modifiedCount > 0) &&
                (!onlyDenied || e.deniedCount > 0) &&
                (q.isEmpty() || e.label.lowercase().contains(q) || e.pkg.lowercase().contains(q))
        }
        adapter.submit(filtered)
        val opMatches = if (q.isEmpty()) emptyList() else searchOps(q)
        renderOpResults(q, opMatches)
        tvEmpty.visibility = if (filtered.isEmpty() && opMatches.isEmpty()) View.VISIBLE else View.GONE
        val modifiedApps = all.count { it.modifiedCount > 0 }
        tvStatus.text = "显示 ${filtered.size} / ${all.size} 个应用 · 已修改 $modifiedApps 个 · 执行方式: ${ShizukuUtil.backendLabel()}"
    }

    /** 按关键字搜索权限项：匹配中文名、op 名、关联权限的中文名 */
    private fun searchOps(q: String): List<OpListActivity.Row> {
        val apps = Repo.apps
        val known = HashSet<String>()
        val rows = ArrayList<OpListActivity.Row>()
        for (m in OpCatalog.available(Repo.sdk)) {
            known.add(m.name)
            val permLabel = m.perm?.let { Repo.permissionLabel(it) }?.lowercase() ?: ""
            if (m.label.lowercase().contains(q) || m.name.lowercase().contains(q) || permLabel.contains(q)) {
                rows.add(OpListActivity.Row(m.name, m.label, apps.count { it.ops[m.name]?.isModified == true }))
            }
        }
        val extras = LinkedHashSet<String>()
        for (a in apps) for ((op, st) in a.ops) {
            if (st.isModified && !known.contains(op) && op.lowercase().contains(q)) extras.add(op)
        }
        for (op in extras) rows.add(OpListActivity.Row(op, op, apps.count { it.ops[op]?.isModified == true }))
        return rows
    }

    private fun renderOpResults(q: String, matches: List<OpListActivity.Row>) {
        opResultsContainer.removeAllViews()
        if (q.isEmpty() || matches.isEmpty()) {
            layoutOpResults.visibility = View.GONE
            return
        }
        layoutOpResults.visibility = View.VISIBLE
        tvOpResultsTitle.text = "匹配的权限 · ${matches.size} 项（点击进入统一管理）"
        val inf = LayoutInflater.from(this)
        val limit = minOf(matches.size, 6)
        for (i in 0 until limit) {
            val row = matches[i]
            val v = inf.inflate(R.layout.item_op_row, opResultsContainer, false)
            v.findViewById<TextView>(R.id.tvOpLabel).text = row.label
            v.findViewById<TextView>(R.id.tvOpName).text = row.name
            val cnt = v.findViewById<TextView>(R.id.tvOpCount)
            if (row.count > 0) {
                cnt.text = "${row.count} 个已修改"
                cnt.setTextColor(Ui.modeColor(this, "foreground"))
            } else {
                cnt.text = "未修改"
                cnt.setTextColor(Ui.modeColor(this, "default"))
            }
            v.setOnClickListener {
                startActivity(Intent(this, OpAppsActivity::class.java).putExtra("op", row.name))
            }
            opResultsContainer.addView(v)
        }
        if (matches.size > limit) {
            val more = TextView(this)
            more.text = "查看全部 ${matches.size} 个匹配权限 →"
            more.textSize = 13f
            more.setTextColor(ContextCompat.getColor(this, R.color.primary))
            val padH = Ui.dp(this, 16)
            more.setPadding(padH, Ui.dp(this, 8), padH, Ui.dp(this, 8))
            more.setOnClickListener {
                startActivity(Intent(this, OpListActivity::class.java).putExtra("query", q))
            }
            opResultsContainer.addView(more)
        }
    }

    // ---------------- Root 授权 ----------------

    private fun autoRequestRoot() {
        if (RootUtil.available || RootUtil.tested) return
        if (RootUtil.wasProbedBefore(this)) return
        Log.i("Root", "first launch: auto request root permission")
        Toast.makeText(this, "正在请求 Root 授权，请在 Magisk / KernelSU 弹窗中点击允许", Toast.LENGTH_LONG).show()
        Thread {
            val ok = RootUtil.probe(this)
            runOnUiThread {
                refreshBanner()
                if (Repo.loaded) applyFilter()
                Toast.makeText(
                    this,
                    if (ok) "已获得 Root 权限" else "Root 授权未通过（可稍后在右上角菜单「Root 授权」中重试）",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.start()
    }

    private fun manualRootAuth() {
        if (RootUtil.available) {
            Toast.makeText(this, "已拥有 Root 权限（${ShizukuUtil.backendLabel()}）", Toast.LENGTH_SHORT).show()
            return
        }
        Log.i("Root", "user requested root auth from menu")
        Toast.makeText(this, "正在请求 Root 授权，请在弹窗中点击允许…", Toast.LENGTH_SHORT).show()
        Thread {
            val ok = RootUtil.probe(this)
            runOnUiThread {
                refreshBanner()
                if (Repo.loaded) applyFilter()
                Toast.makeText(this, if (ok) "已获得 Root 权限" else "未获得 Root 权限（弹窗被拒绝或设备没有 root）", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_op_list -> {
                if (!Repo.loaded) Toast.makeText(this, "数据尚未加载完成，请稍候", Toast.LENGTH_SHORT).show()
                else startActivity(Intent(this, OpListActivity::class.java))
                true
            }
            R.id.action_refresh -> {
                startLoad(true)
                true
            }
            R.id.action_root -> {
                manualRootAuth()
                true
            }
            R.id.action_log -> {
                startActivity(Intent(this, LogActivity::class.java))
                true
            }
            R.id.action_about -> {
                showAbout()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun showAbout() {
        val msg = """
            权限中心 1.0.3

            一个不收费、无广告、无需会员的权限管理工具，界面参考 App Ops。
            通过 Shizuku 或 Root(su) 以 root / shell 身份调用系统 appops 与 pm 命令，
            直接读写系统 AppOps 与运行时权限，不依赖任何已停更应用的私有实现，
            因此在 Android 13 / MIUI 14 等新系统上同样有效。

            主要功能：
            · 应用视图：查看每个应用被修改过的权限，搜索与筛选
            · 权限搜索：主页搜索框可直接搜权限（如"音频焦点"），点结果进入统一管理页，
              可查看所有应用对该权限的设置并批量修改（仅用户应用 / 全部应用）
            · 应用详情：运行时权限开关 + AppOps 权限逐项设置，页内可搜索该应用的权限项
            · 权限视图：按权限项查看哪些应用修改过
            · 强行停止应用 / 重置 AppOps 设置
            · Root 授权：首次启动自动申请，也可在右上角菜单「Root 授权」手动触发

            · 运行日志：记录每一次权限修改与命令执行结果，便于排查问题

            提示：修改系统应用的权限可能导致系统异常，请谨慎操作。
        """.trimIndent()
        AlertDialog.Builder(this)
            .setTitle("关于")
            .setMessage(msg)
            .setPositiveButton("知道了", null)
            .show()
    }
}

class AppListAdapter(private val onClick: (AppEntry) -> Unit) : RecyclerView.Adapter<AppListAdapter.VH>() {
    private var items: List<AppEntry> = emptyList()

    fun submit(list: List<AppEntry>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.ivIcon)
        val name: TextView = v.findViewById(R.id.tvName)
        val summary: TextView = v.findViewById(R.id.tvSummary)
        val badge: TextView = v.findViewById(R.id.tvBadge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        return VH(LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false))
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = items[position]
        holder.icon.setImageDrawable(Repo.icon(e.pkg))
        holder.name.text = e.label
        holder.summary.text = (if (e.isSystem) "[系统] " else "") + e.pkg
        if (e.modifiedCount > 0) {
            holder.badge.visibility = View.VISIBLE
            holder.badge.text = "已修改 ${e.modifiedCount}"
        } else {
            holder.badge.visibility = View.GONE
        }
        holder.itemView.setOnClickListener { onClick(e) }
    }
}
