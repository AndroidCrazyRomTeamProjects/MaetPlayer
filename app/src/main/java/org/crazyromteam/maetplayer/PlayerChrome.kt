package org.crazyromteam.maetplayer

import android.app.Activity
import android.widget.Button
import android.widget.SearchView
import android.widget.TextView

internal interface PlayerChrome {
    fun setTitle(title: String)
    fun setExpanded(expanded: Boolean, animate: Boolean) {}
    fun configureSearch(query: String, onChange: (String) -> Unit)
    fun onDestinationSelected(listener: (Int) -> Unit)
    fun selectDestination(id: Int)
}

internal class DevicePlayerChrome(private val activity: Activity) : PlayerChrome {
    private val destinations = listOf(R.id.navLibrary, R.id.navEditor, R.id.navTools, R.id.navSettings)
    private var onSelect: ((Int) -> Unit)? = null
    override fun setTitle(title: String) { activity.findViewById<TextView>(R.id.deviceTitle).text = title }
    override fun configureSearch(query: String, onChange: (String) -> Unit) {
        activity.findViewById<SearchView>(R.id.fileSearch).apply {
            fun expandSearch(expanded: Boolean) {
                val heading = parent as android.view.ViewGroup
                for (index in 0 until heading.childCount) {
                    val child = heading.getChildAt(index)
                    if (child !== this) child.visibility = if (expanded) android.view.View.GONE else android.view.View.VISIBLE
                }
                layoutParams = layoutParams.apply {
                    width = if (expanded) android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        else (48 * resources.displayMetrics.density).toInt()
                }
            }
            setOnSearchClickListener { expandSearch(true) }
            setOnCloseListener { expandSearch(false); false }
            clearFocus()
            setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String?): Boolean { clearFocus(); return true }
                override fun onQueryTextChange(newText: String?): Boolean { onChange(newText.orEmpty()); return true }
            })
            setQuery(query, false)
            if (query.isNotBlank()) { isIconified = false; expandSearch(true); clearFocus() }
        }
    }
    override fun onDestinationSelected(listener: (Int) -> Unit) {
        onSelect = listener
        destinations.forEach { id ->
            activity.findViewById<Button>(id).setOnClickListener { selectDestination(id) }
        }
    }
    override fun selectDestination(id: Int) {
        destinations.forEach { tab ->
            activity.findViewById<Button>(tab).apply {
                isSelected = tab == id
                setTextColor(if (isSelected) OneUiAppearance.accent(activity) else OneUiAppearance.color(activity, android.R.attr.textColorPrimary))
            }
        }
        onSelect?.invoke(id)
    }
}
