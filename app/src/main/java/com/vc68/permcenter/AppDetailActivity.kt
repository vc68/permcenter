package com.vc68.permcenter

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.materialswitch.MaterialSwitch

class AppDetailActivity : AppCompatActivity() {

    private lateinit var toolbar: MaterialToolbar
    private lateinit var rv: RecyclerView
    private lateinit var progress: ProgressBar
    private lateinit var adapter: DetailAdapter
    private lateinit var etOpFilter: EditText

    private lateinit var pkg: String
    private var showAllOps = false
    private var loading = false
    private var opQuery = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repo.init(this)
        setContentView(R.layout.activity_detail)
        pkg = intent.getStringExtra("pkg") ?: run {
            finish()
            return
        }
        toolbar = findViewById(R.id.toolbar)
        rv = findViewById(R.id.rvDetail)
        progress = findViewById(R.id.progress)

        setSupportActionBar(toolbar)
        toolbar.setNavigationOnClickListener { finish() }

        adapter = DetailAdapter(
            ctx = this,
            onOpClick = { meta, current -> showModeDialog(meta, current) },
            onPermToggle = { perm, checked -> togglePerm(perm, checked) },
            onSectionAction = {
                showAllOps = !showAllOps
                rebuild()
            }
        )
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        etOpFilter = findViewById(R.id.etOpFilter)
        etOpFilter.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                opQuery = s?.toString() ?: ""
                rebuild()
            }
        })

        val entry = Repo.find(pkg)
        if (entry != null) {
            toolbar.title = entry.label
            rebuild()
        } else if (ShizukuUtil.canExec()) {
            // 进程被回收后直接进入本页：重新加载一次数据
            loadAndShow()
        } else {
            Toast.makeText(this, "Shizuku 未授权且无 Root 权限，无法读取权限状态", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadAndShow() {
        if (loading) return
        loading = true
        progress.visibility = View.VISIBLE
        Thread {
            Repo.loadAll()
            runOnUiThread {
                loading = false
                progress.visibility = View.GONE
                val e = Repo.find(pkg)
                if (e != null) {
                    toolbar.title = e.label
                    rebuild()
                } else {
                    Toast.makeText(this, Repo.lastError ?: "未找到应用", Toast.LENGTH_LONG).show()
                    finish()
                }
            }
        }.start()
    }

    private fun rebuild() {
        val entry = Repo.find(pkg) ?: return
        toolbar.title = entry.label
        val q = opQuery.trim().lowercase()
        val searching = q.isNotEmpty()
        Log.i("Detail", "rebuild pkg=$pkg showAll=$showAllOps query=[$q] ops=${entry.ops.size} runtime=${entry.runtimePerms.size}")
        val items = ArrayList<DetailAdapter.Item>()
        items.add(DetailAdapter.Item.Header(entry))

        if (!searching && entry.runtimePerms.isNotEmpty()) {
            items.add(DetailAdapter.Item.Section("运行时权限 · ${entry.runtimePerms.size} 项", null))
            for (p in entry.runtimePerms) items.add(DetailAdapter.Item.PermRow(p))
        }

        val sdk = Repo.sdk
        val available = OpCatalog.available(sdk)
        val order = HashMap<String, Int>()
        OpCatalog.ALL.forEachIndexed { i, m -> order[m.name] = i }

        val all = LinkedHashMap<String, OpMeta>()
        for (m in available) all[m.name] = m
        for (name in entry.ops.keys) if (!all.containsKey(name)) all[name] = OpCatalog.metaFor(name, sdk)

        val ops = LinkedHashMap<String, OpMeta>()
        if (searching) {
            for (m in all.values) {
                val permLabel = m.perm?.let { Repo.permissionLabel(it) }?.lowercase() ?: ""
                if (m.label.lowercase().contains(q) || m.name.lowercase().contains(q) || permLabel.contains(q)) {
                    ops[m.name] = m
                }
            }
        } else if (showAllOps) {
            ops.putAll(all)
        } else {
            for (m in available) if (entry.requests(m)) ops[m.name] = m
            // 没有关联运行时权限的 op（如 TAKE_AUDIO_FOCUS、WAKE_LOCK）不会命中 requests()：
            // 只要系统里对该应用有记录（访问/拒绝历史、或残留覆盖），即使当前是「默认」也要列出来，
            // 否则把它设为「默认」后就会从应用详情里消失。
            for (name in entry.presentOps) {
                if (ops.containsKey(name)) continue
                val m = OpCatalog.find(name) ?: continue
                if (m.since <= sdk && m.perm == null) ops[name] = m
            }
            for (name in entry.ops.keys) if (!ops.containsKey(name)) ops[name] = OpCatalog.metaFor(name, sdk)
        }
        val sorted = ops.values.sortedWith(
            compareBy<OpMeta> { it.category.ordinal }.thenBy { order[it.name] ?: Int.MAX_VALUE }
        )

        val sectionTitle = if (searching) "权限搜索「${opQuery.trim()}」· ${sorted.size} 项" else "应用操作（AppOps）· ${sorted.size} 项"
        items.add(DetailAdapter.Item.Section(sectionTitle, if (searching) null else if (showAllOps) "收起" else "显示全部"))
        if (sorted.isEmpty()) {
            items.add(
                DetailAdapter.Item.Note(
                    if (searching) "没有匹配「${opQuery.trim()}」的权限项"
                    else "此应用没有请求权限，也没有被修改过的 AppOps 项。点「显示全部」可查看系统支持的所有操作。"
                )
            )
        } else {
            for (m in sorted) items.add(DetailAdapter.Item.OpRow(m, entry.ops[m.name]))
        }
        adapter.submit(items)
    }

    private fun showModeDialog(meta: OpMeta, current: String?) {
        val opts = Ui.optionsFor(this, meta, current)
        val labels = opts.map { it.label }.toTypedArray()
        val checked = opts.indexOfFirst { it.mode == (current ?: "default") }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(meta.label)
            .setSingleChoiceItems(labels, checked) { d, which ->
                d.dismiss()
                applyOp(meta, opts[which].mode)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun applyOp(meta: OpMeta, mode: String) {
        val entry = Repo.find(pkg) ?: return
        val current = entry.ops[meta.name]?.mode ?: "default"
        Log.i("Detail", "applyOp pkg=$pkg op=${meta.name} ${current} -> $mode")
        if (mode == current) {
            Toast.makeText(this, "${meta.label} 已是「${Ui.modeLabel(mode)}」模式，未修改", Toast.LENGTH_SHORT).show()
            return
        }
        Thread {
            val r = Repo.setOp(pkg, meta.name, mode)
            if (r.ok) Repo.refreshOps()
            runOnUiThread {
                if (r.ok) {
                    rebuild()
                    Toast.makeText(this, "${meta.label}：${Ui.modeLabel(mode)}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "设置失败：${r.errorText()}", Toast.LENGTH_LONG).show()
                    rebuild()
                }
            }
        }.start()
    }

    private fun togglePerm(perm: RuntimePerm, grant: Boolean) {
        Log.i("Detail", "togglePerm pkg=$pkg perm=${perm.name} grant=$grant")
        Thread {
            val r = Repo.setRuntimePerm(pkg, perm.name, grant)
            if (r.ok) Repo.refreshOps()
            Repo.refreshRuntimePerms(pkg)
            runOnUiThread {
                if (r.ok) {
                    Toast.makeText(this, "${perm.label}：${if (grant) "已允许" else "已拒绝"}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "操作失败：${r.errorText()}", Toast.LENGTH_LONG).show()
                }
                rebuild()
            }
        }.start()
    }

    private fun refreshAll() {
        if (loading) return
        loading = true
        progress.visibility = View.VISIBLE
        Thread {
            Repo.refreshOps()
            Repo.refreshRuntimePerms(pkg)
            runOnUiThread {
                loading = false
                progress.visibility = View.GONE
                rebuild()
            }
        }.start()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_refresh -> {
                refreshAll()
                true
            }
            R.id.action_force_stop -> {
                Log.i("Detail", "forceStop pkg=$pkg")
                Thread {
                    val r = Repo.forceStop(pkg)
                    runOnUiThread {
                        Toast.makeText(this, if (r.ok) "已强行停止" else "操作失败：${r.errorText()}", Toast.LENGTH_SHORT).show()
                    }
                }.start()
                true
            }
            R.id.action_app_info -> {
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
                } catch (t: Throwable) {
                    Toast.makeText(this, "无法打开系统应用信息页", Toast.LENGTH_SHORT).show()
                }
                true
            }
            R.id.action_reset_ops -> {
                AlertDialog.Builder(this)
                    .setTitle("重置 AppOps 设置")
                    .setMessage("将清除该应用所有手动设置的 AppOps 模式（恢复默认），不会卸载应用，也不会改动运行时权限的授予状态。确定继续吗？")
                    .setPositiveButton("重置") { _, _ ->
                        Log.i("Detail", "resetAppOps pkg=$pkg")
                        Thread {
                            val r = Repo.resetAppOps(pkg)
                            if (r.ok) Repo.refreshOps()
                            runOnUiThread {
                                Toast.makeText(this, if (r.ok) "已重置" else "重置失败：${r.errorText()}", Toast.LENGTH_SHORT).show()
                                rebuild()
                            }
                        }.start()
                    }
                    .setNegativeButton("取消", null)
                    .show()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }
}

class DetailAdapter(
    private val ctx: Context,
    private val onOpClick: (OpMeta, String?) -> Unit,
    private val onPermToggle: (RuntimePerm, Boolean) -> Unit,
    private val onSectionAction: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    sealed class Item {
        data class Header(val entry: AppEntry) : Item()
        data class Section(val title: String, val action: String?) : Item()
        data class OpRow(val meta: OpMeta, val state: OpState?) : Item()
        data class PermRow(val perm: RuntimePerm) : Item()
        data class Note(val text: String) : Item()
    }

    private var items: List<Item> = emptyList()

    fun submit(list: List<Item>) {
        items = list
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is Item.Header -> 0
        is Item.Section -> 1
        is Item.OpRow -> 2
        is Item.PermRow -> 3
        is Item.Note -> 4
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return when (viewType) {
            0 -> HeaderVH(inf.inflate(R.layout.item_header, parent, false))
            1 -> SectionVH(inf.inflate(R.layout.item_section, parent, false))
            2 -> OpVH(inf.inflate(R.layout.item_op, parent, false))
            3 -> PermVH(inf.inflate(R.layout.item_perm, parent, false))
            else -> NoteVH(inf.inflate(android.R.layout.simple_list_item_1, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val it = items[position]) {
            is Item.Header -> (holder as HeaderVH).bind(it.entry)
            is Item.Section -> (holder as SectionVH).bind(it)
            is Item.OpRow -> (holder as OpVH).bind(it)
            is Item.PermRow -> (holder as PermVH).bind(it.perm)
            is Item.Note -> (holder as NoteVH).bind(it.text)
        }
    }

    inner class HeaderVH(v: View) : RecyclerView.ViewHolder(v) {
        private val icon: ImageView = v.findViewById(R.id.ivAppIcon)
        private val name: TextView = v.findViewById(R.id.tvAppName)
        private val info: TextView = v.findViewById(R.id.tvAppInfo)
        private val pkg: TextView = v.findViewById(R.id.tvAppPkg)
        fun bind(e: AppEntry) {
            icon.setImageDrawable(Repo.icon(e.pkg))
            name.text = e.label
            val ver = if (e.versionName.isNotBlank()) "版本 ${e.versionName} · " else ""
            info.text = "${ver}uid ${e.uid}${if (e.isSystem) " · 系统应用" else ""}${if (!e.enabled) " · 已停用" else ""}"
            pkg.text = e.pkg
        }
    }

    inner class SectionVH(v: View) : RecyclerView.ViewHolder(v) {
        private val title: TextView = v.findViewById(R.id.tvSectionTitle)
        private val action: TextView = v.findViewById(R.id.tvSectionAction)
        fun bind(s: Item.Section) {
            title.text = s.title
            if (s.action != null) {
                action.visibility = View.VISIBLE
                action.text = s.action
                action.setOnClickListener { onSectionAction() }
            } else {
                action.visibility = View.GONE
                action.setOnClickListener(null)
            }
        }
    }

    inner class OpVH(v: View) : RecyclerView.ViewHolder(v) {
        private val label: TextView = v.findViewById(R.id.tvOpLabel)
        private val sub: TextView = v.findViewById(R.id.tvOpSub)
        private val mode: TextView = v.findViewById(R.id.tvMode)
        fun bind(o: Item.OpRow) {
            val meta = o.meta
            val st = o.state
            label.text = meta.label
            sub.text = when {
                st?.switchOp != null -> "受 ${st.switchOp} 控制"
                meta.perm != null -> "关联权限：${Repo.permissionLabel(meta.perm)}"
                meta.name == meta.label -> "系统扩展操作（未收录）"
                else -> meta.name
            }
            mode.text = Ui.modeLabel(st?.mode)
            mode.setTextColor(Ui.modeColor(ctx, st?.mode))
            itemView.setOnClickListener { onOpClick(meta, st?.mode) }
        }
    }

    inner class PermVH(v: View) : RecyclerView.ViewHolder(v) {
        private val label: TextView = v.findViewById(R.id.tvPermLabel)
        private val name: TextView = v.findViewById(R.id.tvPermName)
        private val sw: MaterialSwitch = v.findViewById(R.id.swPerm)
        fun bind(p: RuntimePerm) {
            label.text = p.label
            name.text = p.name
            sw.setOnCheckedChangeListener(null)
            sw.isChecked = p.granted
            sw.setOnCheckedChangeListener { _, checked -> onPermToggle(p, checked) }
        }
    }

    inner class NoteVH(v: View) : RecyclerView.ViewHolder(v) {
        private val tv: TextView = v as TextView
        fun bind(text: String) {
            tv.text = text
            tv.textSize = 13f
            tv.setTextColor(Ui.modeColor(ctx, "default"))
            val pad = Ui.dp(ctx, 16)
            tv.setPadding(pad, pad, pad, pad)
        }
    }
}
