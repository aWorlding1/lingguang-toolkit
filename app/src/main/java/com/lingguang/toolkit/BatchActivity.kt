package com.lingguang.toolkit

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.lingguang.toolkit.UiKit.simpleScreen
import com.lingguang.toolkit.core.extract.BatchLinks
import com.lingguang.toolkit.core.extract.BatchSelection
import com.lingguang.toolkit.core.jobs.JobQueue

/**
 * Multi-link batch screen (v1.12.0) — the missing UI on top of the
 * existing core parser:
 *
 *  1. paste a block of text with MULTIPLE links (share links and
 *     profile-homepage links mixed) into one box;
 *  2. 解析链接 parses it with [BatchLinks] and shows a results list
 *     with checkboxes — default ALL selected;
 *  3. 批量提取 enqueues the selected SINGLE links through the
 *     existing batch queue ([BatchService], EXTRACT_AND_PACKAGE);
 *  4. a profile link is never enqueued — tapping its row opens the
 *     existing [ProfileActivity] per-app selection screen instead;
 *  5. unparseable lines are shown BY NAME as "无法识别" rows, never
 *     silently dropped; duplicate links collapse to one row.
 *
 * No new settings. UiKit 2.0 style (programmatic, like
 * ProfileActivity). The pre-extraction all-files gate runs before
 * anything is enqueued.
 */
class BatchActivity : AppCompatActivity() {

    companion object {
        /** Pre-filled paste text (e.g. a multi-link share from another app). */
        const val EXTRA_TEXT = "text"
    }

    private var rows: List<BatchSelection.Row> = emptyList()
    private lateinit var etPaste: EditText
    private lateinit var rvLinks: RecyclerView
    private lateinit var tvStatus: TextView
    private lateinit var btnExtractSelected: MaterialButton
    private lateinit var btnToggleAll: MaterialButton
    private var adapter: BatchLinkAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = simpleScreen("批量粘贴")
        col.addView(UiKit.body(this, "一次粘贴多条分享文字或链接（每条一行，或空行分隔）。分享链接和作者主页链接可以混在一起。"))
        etPaste = EditText(this).apply {
            hint = "粘贴多条灵光分享文字或链接…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 4
            maxLines = 8
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 24 }
        }
        col.addView(etPaste)
        val btnParse = UiKit.filledButton(this, "解析链接") { parseLinks() }
        col.addView(btnParse)
        btnToggleAll = UiKit.tonalButton(this, "全不选") { toggleAll() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 16 }
        }
        col.addView(btnToggleAll)
        rvLinks = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@BatchActivity)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 8 }
        }
        col.addView(rvLinks)
        tvStatus = UiKit.label(this, "")
        col.addView(tvStatus)
        btnExtractSelected = UiKit.ctaButton(this, "批量提取") { extractSelected() }.apply {
            isEnabled = false
        }
        col.addView(btnExtractSelected)

        intent.getStringExtra(EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let {
            etPaste.setText(it)
            parseLinks()
        }
    }

    private fun parseLinks() {
        val batch = BatchLinks.parse(etPaste.text.toString())
        rows = BatchSelection.rowsFor(batch)
        adapter = BatchLinkAdapter(
            rows,
            onToggle = { index ->
                rows = BatchSelection.toggle(rows, index)
                adapter?.submit(rows)
                refreshCta()
            },
            onOpenProfile = { row ->
                val link = row.link ?: return@BatchLinkAdapter
                val intent = Intent(this, ProfileActivity::class.java)
                intent.putExtra(ProfileActivity.EXTRA_LINK, link.cleanUrl)
                startActivity(intent)
            },
        )
        rvLinks.adapter = adapter
        val linkCount = rows.count { it.link != null }
        val profileCount = rows.count { it.isProfile }
        val badCount = rows.count { it.isBad }
        tvStatus.text = buildString {
            append("识别出 $linkCount 个链接")
            if (profileCount > 0) append("（其中 $profileCount 个作者主页，点开单独选应用）")
            if (badCount > 0) append("，$badCount 行无法识别（已列出，不会丢掉）")
            if (rows.isEmpty()) append("——请先粘贴包含灵光链接的内容")
        }
        refreshCta()
    }

    private fun toggleAll() {
        val allSelected = rows.filter { it.selectable }.all { it.selected }
        rows = BatchSelection.toggleAll(rows, !allSelected)
        adapter?.submit(rows)
        refreshCta()
    }

    private fun refreshCta() {
        val singles = BatchSelection.selectedSingleLinks(rows)
        btnExtractSelected.isEnabled = singles.isNotEmpty()
        btnExtractSelected.text =
            if (singles.isEmpty()) "批量提取" else "批量提取（${singles.size} 个）"
        btnToggleAll.text =
            if (rows.filter { it.selectable }.all { it.selected }) "全不选" else "全选"
    }

    private fun extractSelected() {
        val singles = BatchSelection.selectedSingleLinks(rows)
        if (singles.isEmpty()) {
            toast("先勾选要提取的分享链接（作者主页链接要点开单独选应用）")
            return
        }
        // Pre-extraction gate: prompt for the all-files grant FIRST
        // when the chosen output needs it; never start and fail halfway.
        AllFilesGate.ensure(this) {
            val presetName = PresetStore.active(this).name
            for (link in singles) {
                BatchService.enqueue(
                    this,
                    JobQueue.JobSpec(
                        label = link.id,
                        kind = JobQueue.Kind.EXTRACT_AND_PACKAGE,
                        input = link.cleanUrl,
                        presetName = presetName,
                    ),
                )
            }
            toast("已加入批量队列：${singles.size} 个，后台继续执行")
            finish()
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}

/** Checkbox rows for the batch screen (programmatic, UiKit 2.0 type). */
private class BatchLinkAdapter(
    private var rows: List<BatchSelection.Row>,
    private val onToggle: (Int) -> Unit,
    private val onOpenProfile: (BatchSelection.Row) -> Unit,
) : RecyclerView.Adapter<BatchLinkAdapter.ViewHolder>() {

    class ViewHolder(val root: LinearLayout, val check: CheckBox, val title: TextView, val detail: TextView) :
        RecyclerView.ViewHolder(root)

    fun submit(newRows: List<BatchSelection.Row>) {
        rows = newRows
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val context = parent.context
        val check = CheckBox(context)
        val title = TextView(context).apply {
            setTextAppearance(R.style.TextAppearance_Toolkit_Title)
        }
        val detail = TextView(context).apply {
            setTextAppearance(R.style.TextAppearance_Toolkit_Label)
        }
        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(title)
            addView(detail)
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 16 }
            addView(check)
            addView(textCol)
            setPadding(0, 8, 0, 8)
        }
        return ViewHolder(root, check, title, detail)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val row = rows[position]
        holder.title.text = "${row.displayName}（${row.kindLabel}）"
        holder.detail.text = row.detailLine
        holder.check.isChecked = row.selected
        holder.check.isEnabled = row.selectable
        holder.check.setOnClickListener { onToggle(position) }
        holder.root.setOnClickListener {
            if (row.isProfile) onOpenProfile(row)
            else if (row.selectable) onToggle(position)
        }
    }

    override fun getItemCount(): Int = rows.size
}
