package org.crazyromteam.maetplayer

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import java.io.File

internal data class SpiFileItem(val file: File, val size: Long, val modified: Long)

/** Selection belongs to the file path, never to a particular recycled view. */
internal class SpiFileAdapter(
    private val thumbnails: SpiThumbnailLoader,
    private val onSelected: (File) -> Unit
) : ListAdapter<SpiFileItem, SpiFileAdapter.Holder>(object : DiffUtil.ItemCallback<SpiFileItem>() {
    override fun areItemsTheSame(old: SpiFileItem, new: SpiFileItem) = old.file.absolutePath == new.file.absolutePath
    override fun areContentsTheSame(old: SpiFileItem, new: SpiFileItem) = old == new
}) {
    private var selectedPath: String? = null

    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }

    fun submitFiles(files: List<File>, onCommitted: () -> Unit = {}) {
        submitList(files.map { SpiFileItem(it, it.length(), it.lastModified()) }, onCommitted)
    }

    fun refreshThumbnails() = notifyItemRangeChanged(0, itemCount)

    fun select(file: File?) {
        val previous = selectedPath
        selectedPath = file?.absolutePath
        if (previous == selectedPath) return
        currentList.forEachIndexed { index, item ->
            if (item.file.absolutePath == previous || item.file.absolutePath == selectedPath) {
                notifyItemChanged(index, SELECTION)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(parent)
    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))
    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty()) holder.updateSelection(getItem(position).file) else holder.bind(getItem(position))
    }
    override fun onViewRecycled(holder: Holder) { holder.clear(); super.onViewRecycled(holder) }

    inner class Holder(parent: ViewGroup) : RecyclerView.ViewHolder(ArtworkCard(parent.context)) {
        private val card = itemView as ArtworkCard
        private val context = parent.context
        private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
        private val picture = ImageView(context)
        private val name = TextView(context)
        private val details = TextView(context)
        private var request: SpiThumbnailLoader.Request? = null
        private var boundItem: SpiFileItem? = null

        init {
            card.apply {
                radius = dp(18).toFloat()
                isClickable = true
                isFocusable = true
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
                setOnClickListener {
                    val position = bindingAdapterPosition
                    if (position != RecyclerView.NO_POSITION) onSelected(getItem(position).file)
                }
            }
            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
            }
            picture.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    context.resources.getDimensionPixelSize(R.dimen.library_thumbnail_height))
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            name.apply {
                setTextColor(OneUiAppearance.color(context, android.R.attr.textColorPrimary))
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                minLines = 2
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setPadding(0, dp(8), 0, 0)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            details.apply {
                setTextColor(OneUiAppearance.color(context, android.R.attr.textColorSecondary))
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            column.addView(picture)
            column.addView(name)
            column.addView(details)
            card.addView(column)
        }

        fun bind(item: SpiFileItem) {
            clear()
            boundItem = item
            name.text = item.file.name
            details.text = context.getString(R.string.main_file_size, item.size / 1024)
            card.contentDescription = context.getString(R.string.main_file_details,
                item.size / 1024, item.file.absolutePath)
            card.tag = item.file
            showPlaceholder()
            updateSelection(item.file)
            request = thumbnails.load(item.file) { bitmap ->
                if (boundItem != item) return@load
                if (bitmap != null) {
                    picture.imageTintList = null
                    picture.setImageBitmap(bitmap)
                }
            }
        }

        fun updateSelection(file: File) {
            val selected = file.absolutePath == selectedPath
            card.isSelected = selected
            card.strokeColor = OneUiAppearance.accent(context)
            card.strokeWidth = if (selected) dp(2) else 0
            card.setCardBackgroundColor(OneUiAppearance.color(context,
                if (selected) androidx.appcompat.R.attr.colorControlHighlight
                else androidx.appcompat.R.attr.colorBackgroundFloating))
        }

        private fun showPlaceholder() {
            picture.setImageResource(dev.oneuiproject.oneui.R.drawable.ic_oui_image)
            picture.imageTintList = ColorStateList.valueOf(OneUiAppearance.accent(context))
        }

        fun clear() {
            request?.cancel()
            request = null
            boundItem = null
            picture.setImageDrawable(null)
        }
    }

    private companion object { const val SELECTION = "selection" }
}
