package com.lingguang.toolkit

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.lingguang.toolkit.core.extract.ProfileApp
import com.lingguang.toolkit.databinding.ItemProfileAppBinding

/**
 * Author-homepage app list (v1.1.0): cover thumbnail, name, meta, and a
 * per-item 提取 button. Each item tracks its own state (idle /
 * extracting / done / failed); a done item's button becomes 查看 and
 * re-opens the extracted bundle as the current one.
 */
class ProfileAdapter(
    private val apps: List<ProfileApp>,
    private val onExtract: (ProfileApp) -> Unit,
    private val onSelect: (ProfileApp) -> Unit,
) : RecyclerView.Adapter<ProfileAdapter.ViewHolder>() {

    enum class State { IDLE, EXTRACTING, DONE, FAILED }

    private val states = mutableMapOf<Int, Pair<State, String?>>()
    /** Package state per item (v1.2.0, package-all): shown alongside the extract state. */
    private val packageStates = mutableMapOf<Int, String>()
    /** ContentIds published since the last visit (follow new-app highlight). */
    var newIds: Set<String> = emptySet()

    fun setPackageState(app: ProfileApp, text: String) {
        val pos = apps.indexOfFirst { it.index == app.index }
        if (pos < 0) return
        packageStates[app.index] = text
        notifyItemChanged(pos)
    }

    fun packageStateOf(app: ProfileApp): String? = packageStates[app.index]

    class ViewHolder(val binding: ItemProfileAppBinding) : RecyclerView.ViewHolder(binding.root)

    fun stateOf(app: ProfileApp): State = states[app.index]?.first ?: State.IDLE

    fun setState(app: ProfileApp, state: State, message: String? = null) {
        val pos = apps.indexOfFirst { it.index == app.index }
        if (pos < 0) return
        states[app.index] = state to message
        notifyItemChanged(pos)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemProfileAppBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val app = apps[position]
        val b = holder.binding
        CoverLoader.load(app.coverImage, b.ivCover)
        val isNew = app.contentId != null && app.contentId in newIds
        b.tvAppName.text = (if (isNew) "🆕 " else "") + (app.appName ?: app.title ?: "未命名应用")
        b.tvAppMeta.text = buildString {
            app.version?.let { append("v$it  ") }
            app.praiseCount?.let { append("赞 $it  ") }
            app.favoriteCount?.let { append("收藏 $it  ") }
            app.createTimeText?.let { append(it) }
        }.ifBlank { app.summary ?: "" }

        val (state, message) = states[app.index] ?: (State.IDLE to null)
        val pkg = packageStates[app.index]
        fun statusText(base: String?): String? {
            val parts = listOfNotNull(base, pkg)
            return parts.joinToString(" · ").takeIf { it.isNotEmpty() }
        }
        when (state) {
            State.IDLE -> {
                val text = statusText(null)
                b.tvItemStatus.visibility = if (text == null) View.GONE else View.VISIBLE
                b.tvItemStatus.text = text ?: ""
                b.btnExtractItem.isEnabled = true
                b.btnExtractItem.text = b.root.context.getString(R.string.btn_extract_item)
            }
            State.EXTRACTING -> {
                b.tvItemStatus.visibility = View.VISIBLE
                b.tvItemStatus.text = statusText(b.root.context.getString(R.string.item_status_extracting)) ?: ""
                b.btnExtractItem.isEnabled = false
                b.btnExtractItem.text = b.root.context.getString(R.string.btn_extract_item)
            }
            State.DONE -> {
                b.tvItemStatus.visibility = View.VISIBLE
                b.tvItemStatus.text = statusText(b.root.context.getString(R.string.item_status_done)) ?: ""
                b.btnExtractItem.isEnabled = true
                b.btnExtractItem.text = "查看"
            }
            State.FAILED -> {
                b.tvItemStatus.visibility = View.VISIBLE
                b.tvItemStatus.text = statusText(
                    b.root.context.getString(
                        R.string.item_status_failed,
                        message ?: "未知错误",
                    ),
                ) ?: ""
                b.btnExtractItem.isEnabled = true
                b.btnExtractItem.text = "重试"
            }
        }
        val action: () -> Unit = {
            if (stateOf(app) == State.DONE) onSelect(app) else onExtract(app)
        }
        b.btnExtractItem.setOnClickListener { action() }
        b.root.setOnClickListener { action() }
    }

    override fun getItemCount(): Int = apps.size
}
