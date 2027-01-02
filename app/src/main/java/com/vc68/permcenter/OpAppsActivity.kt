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
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton

/** 单个权限项（op）的「统一管理」页：列出所有应用，可逐个或批量修改。 */
class OpAppsActivity : AppCompatActivity() {

    private lateinit var toolbar: MaterialToolbar
    private lateinit var rv: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var tvSummary: TextView
    private lateinit var btnBatch: MaterialButton
    private lateinit var etAppSearch: EditText
    private lateinit var adapter: OpAppsAdapter
    private lateinit var meta: OpMeta

    private var query = ""
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repo.init(this)
        setContentView(R.layout.activity_op_apps)
        val op = intent.getStringExtra("op") ?: run {
            finish()
            return
        }
        meta = OpCatalog.metaFor(op, Repo.sdk)
        toolbar = findViewById(R.id.toolbar)
        rv = findViewById(R.id.rvOpApps)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvSummary = findViewById(R.id.tvOpSummary)
        btnBatch = findViewById(R.id.btnBatch)
        etAppSearch = findViewById(R.id.etAppSearch)

        setSupportActionBar(toolbar)
        toolbar.title = meta.label
        toolbar.setNavigationOnClickListener { finish() }

        adapter = OpAppsAdapter(
            opName = meta.name,
            onClick = { entry -> showModeDialog(entry) },
            onLongClick = { entry ->
                startActivity(Intent(this, AppDetailActivity::class.java).putExtra("pkg", entry.pkg))
            }
        )
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        etAppSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                rebuild()
            }
        })

        btnBatch.setOnClickListener { showBatchDialog() }
        rebuild()
    }

    override fun onResume() {
        super.onResume()
        if (Repo.loaded) rebuild()
    }

    private fun rebuild() {
        if (busy) return
        val all = Repo.apps
        val q = query.trim().lowercase()
        val filtered = all.filter { q.isEmpty() || it.label.lowercase().contains(q) || it.pkg.lowercase().contains(q) }
        val modified = filtered.filter { it.ops[meta.name]?.isModified == true }
        val others = filtered.filter { it.ops[meta.name]?.isModified != true }
        val list = modified + others
        adapter.submit(list)
        tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        val totalModified = all.count { it.ops[meta.name]?.isModified == true }
        tvSummary.text = "共 ${all.size} 个应用 · 已修改 $totalModified 个 · 点按单个修改，长按进应用详情"
    }

    private fun showModeDialog(entry: AppEntry) {
        val current = entry.ops[meta.name]?.mode
        val opts = Ui.optionsFor(this, meta, current)
        val labels = opts.map { it.label }.toTypedArray()
        val checked = opts.indexOfFirst { it.mode == (current ?: "default") }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("${entry.label} · ${meta.label}")
            .setSingleChoiceItems(labels, checked) { d, which ->
                d.dismiss()
                applyOp(entry, opts[which].mode)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun applyOp(entry: AppEntry, mode: String) {
        val current = entry.ops[meta.name]?.mode ?: "default"
        Log.i("OpApps", "applyOp pkg=${entry.pkg} op=${meta.name} ${current} -> $mode")
        if (mode == current) {
            Toast.makeText(this, "「${entry.label}」已是「${Ui.modeLabel(mode)}」模式，未修改", Toast.LENGTH_SHORT).show()
            return
        }
        Thread {
            val r = Repo.setOp(entry.pkg, meta.name, mode)
            if (r.ok) Repo.refreshOps()
            runOnUiThread {
                if (r.ok) {
                    Toast.makeText(this, "${entry.label}：${Ui.modeLabel(mode)}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "设置失败：${r.errorText()}", Toast.LENGTH_LONG).show()
                }
                rebuild()
            }
        }.start()
    }

    // ---------------- 批量设置 ----------------

    private fun showBatchDialog() {
        val current = Repo.apps.firstOrNull { it.ops[meta.name]?.isModified == true }?.ops?.get(meta.name)?.mode
        val opts = Ui.optionsFor(this, meta, current)
        val labels = opts.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("批量设置「${meta.label}」")
            .setSingleChoiceItems(labels, -1) { d, which ->
                d.dismiss()
                confirmBatch(opts[which])
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmBatch(opt: ModeOption) {
        val apps = Repo.apps
        val userApps = apps.filter { !it.isSystem }
        val msg = "将把「${meta.label}」统一设置为「${opt.label}」。\n\n请选择作用范围：\n· 仅用户应用：${userApps.size} 个\n· 全部应用（含系统）：${apps.size} 个\n\n批量修改系统应用的权限可能导致系统异常，请谨慎选择。"
        AlertDialog.Builder(this)
            .setTitle("确认批量设置")
            .setMessage(msg)
            .setPositiveButton("仅用户应用 (${userApps.size})") { _, _ -> runBatch(userApps, opt) }
            .setNeutralButton("全部应用 (${apps.size})") { _, _ -> runBatch(apps, opt) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun runBatch(targets: List<AppEntry>, opt: ModeOption) {
        if (busy) {
            Toast.makeText(this, "正在批量处理中，请稍候…", Toast.LENGTH_SHORT).show()
            return
        }
        if (targets.isEmpty()) return
        busy = true
        btnBatch.isEnabled = false
        // 「默认」不能写 default（Android 13 会存成显式 MODE_DEFAULT(3) 并导致该 op 被拒绝），要写 op 真正的默认模式
        val cmdMode = if (opt.mode == "default") (meta.defaultMode ?: "allow") else opt.mode
        Log.i("Batch", "batch set op=${meta.name} mode=${opt.mode} cmd=$cmdMode targets=${targets.size}")
        val pkgs = targets.map { it.pkg }
        val sb = StringBuilder()
        sb.append("ok=0; fail=0\n")
        sb.append("for p in ").append(pkgs.joinToString(" ")).append("; do\n")
        sb.append("  if appops set \"\$p\" ").append(meta.name).append(' ').append(cmdMode)
            .append(" >/dev/null 2>&1; then ok=\$((ok+1)); else fail=\$((fail+1)); echo \"FAIL \$p\"; fi\n")
        sb.append("done\n")
        sb.append("appops write-settings >/dev/null 2>&1\n")
        sb.append("echo \"BATCH_DONE ok=\$ok fail=\$fail\"\n")
        val script = sb.toString()
        tvSummary.text = "正在批量设置 ${targets.size} 个应用，请稍候…"
        Thread {
            val r = ShizukuUtil.exec(script, 300)
            if (r.ok) Repo.refreshOps()
            val doneLine = r.out.lineSequence().lastOrNull { it.startsWith("BATCH_DONE") }
            Log.i("Batch", "batch done code=${r.code} result=$doneLine err=${r.err.take(200)}")
            runOnUiThread {
                busy = false
                btnBatch.isEnabled = true
                if (doneLine != null) {
                    val result = doneLine.removePrefix("BATCH_DONE ").replace("ok=", "成功 ").replace("fail=", "失败 ")
                    Toast.makeText(this, "批量设置完成：$result 个应用", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "批量设置失败：${r.errorText()}", Toast.LENGTH_LONG).show()
                }
                rebuild()
            }
        }.start()
    }
}

class OpAppsAdapter(
    private val opName: String,
    private val onClick: (AppEntry) -> Unit,
    private val onLongClick: (AppEntry) -> Unit
) : RecyclerView.Adapter<OpAppsAdapter.VH>() {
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

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = items[position]
        val mode = e.ops[opName]?.mode
        holder.icon.setImageDrawable(Repo.icon(e.pkg))
        holder.name.text = e.label
        holder.summary.text = (if (e.isSystem) "[系统] " else "") + e.pkg
        holder.badge.visibility = View.VISIBLE
        holder.badge.text = Ui.modeLabel(mode)
        holder.badge.setTextColor(Ui.modeColor(holder.itemView.context, mode))
        holder.itemView.setOnClickListener { onClick(e) }
        holder.itemView.setOnLongClickListener {
            onLongClick(e)
            true
        }
    }
}
