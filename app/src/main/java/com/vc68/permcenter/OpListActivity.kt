package com.vc68.permcenter

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar

class OpListActivity : AppCompatActivity() {

    data class Row(val name: String, val label: String, val count: Int, val permLabel: String = "")

    private lateinit var toolbar: MaterialToolbar
    private lateinit var etSearch: EditText
    private lateinit var rv: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var adapter: OpListAdapter
    private var all: List<Row> = emptyList()
    private var query = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repo.init(this)
        setContentView(R.layout.activity_op_list)
        toolbar = findViewById(R.id.toolbar)
        etSearch = findViewById(R.id.etOpSearch)
        rv = findViewById(R.id.rvOps)
        tvEmpty = findViewById(R.id.tvEmpty)

        setSupportActionBar(toolbar)
        toolbar.setNavigationOnClickListener { finish() }

        adapter = OpListAdapter { row ->
            startActivity(Intent(this, OpAppsActivity::class.java).putExtra("op", row.name))
        }
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                applyFilter()
            }
        })

        val initQ = intent.getStringExtra("query")
        if (!initQ.isNullOrEmpty()) {
            query = initQ
            etSearch.setText(initQ)
            etSearch.setSelection(initQ.length)
        }
        buildRows()
    }

    override fun onResume() {
        super.onResume()
        if (Repo.loaded) buildRows()
    }

    private fun buildRows() {
        val apps = Repo.apps
        val sdk = Repo.sdk
        val rows = ArrayList<Row>()
        val known = HashSet<String>()
        for (m in OpCatalog.available(sdk)) {
            known.add(m.name)
            val c = apps.count { it.ops[m.name]?.isModified == true }
            val pl = m.perm?.let { Repo.permissionLabel(it) }?.lowercase() ?: ""
            rows.add(Row(m.name, m.label, c, pl))
        }
        // 未收录但系统里存在的 op（例如 MIUI 私有 op）
        val extra = LinkedHashMap<String, Int>()
        for (a in apps) {
            for ((op, st) in a.ops) {
                if (st.isModified && !known.contains(op)) extra[op] = (extra[op] ?: 0) + 1
            }
        }
        for ((op, c) in extra) rows.add(Row(op, op, c))
        all = rows
        applyFilter()
    }

    private fun applyFilter() {
        val q = query.trim().lowercase()
        val list = if (q.isEmpty()) all else all.filter {
            it.label.lowercase().contains(q) || it.name.lowercase().contains(q) || it.permLabel.contains(q)
        }
        adapter.submit(list)
        tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }
}

class OpListAdapter(private val onClick: (OpListActivity.Row) -> Unit) : RecyclerView.Adapter<OpListAdapter.VH>() {
    private var items: List<OpListActivity.Row> = emptyList()

    fun submit(list: List<OpListActivity.Row>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val label: TextView = v.findViewById(R.id.tvOpLabel)
        val name: TextView = v.findViewById(R.id.tvOpName)
        val count: TextView = v.findViewById(R.id.tvOpCount)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_op_row, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val r = items[position]
        holder.label.text = r.label
        holder.name.text = r.name
        if (r.count > 0) {
            holder.count.text = "${r.count} 个应用已修改"
            holder.count.setTextColor(Ui.modeColor(holder.itemView.context, "foreground"))
        } else {
            holder.count.text = "未修改"
            holder.count.setTextColor(Ui.modeColor(holder.itemView.context, "default"))
        }
        holder.itemView.setOnClickListener { onClick(r) }
    }
}
