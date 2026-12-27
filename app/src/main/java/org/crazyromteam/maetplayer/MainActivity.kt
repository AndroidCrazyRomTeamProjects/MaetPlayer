package org.crazyromteam.maetplayer

import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.appcompat.widget.SearchView
import androidx.core.view.MenuProvider
import dev.oneuiproject.oneui.layout.ToolbarLayout
import org.crazyromteam.maetplayer.databinding.ActivityMainBinding

/** Owns the OneUI library screen, toolbar search, and floating destinations. */
@androidx.annotation.RequiresApi(28)
class MainActivity : OneUiActivity() {
    private lateinit var binding: ActivityMainBinding

    internal override fun createController(): UiController {
        binding = ActivityMainBinding.inflate(layoutInflater)
        binding.bottomNavigation.seslSetUpdateAnimation(true)
        setContentView(binding.root)
        return PlayerController(this, LibraryScreen())
    }

    private inner class LibraryScreen : PlayerChrome {
        private var librarySelected = true

        override fun setTitle(title: String) {
            binding.toolbarLayout.setTitle(title)
            librarySelected = title == getString(R.string.nav_library)
            binding.toolbarLayout.toolbar.menu.findItem(R.id.actionSearch)?.isVisible = librarySelected
            if (!librarySelected && binding.toolbarLayout.isSearchMode) binding.toolbarLayout.endSearchMode()
        }
        override fun setExpanded(expanded: Boolean, animate: Boolean) {
            binding.toolbarLayout.isExpandable = expanded
            binding.toolbarLayout.setExpanded(expanded, animate)
        }
        override fun configureSearch(query: String, onChange: (String) -> Unit) {
            var currentQuery = query
            val listener = object : ToolbarLayout.SearchModeListener {
                override fun onSearchModeToggle(searchView: SearchView, isActive: Boolean) {
                    if (isActive) {
                        searchView.queryHint = getString(R.string.search_files)
                        searchView.setQuery(currentQuery, false)
                    } else {
                        currentQuery = ""
                        onChange("")
                    }
                }
                override fun onQueryTextSubmit(query: String?): Boolean = true
                override fun onQueryTextChange(newText: String?): Boolean {
                    currentQuery = newText.orEmpty()
                    onChange(currentQuery)
                    return true
                }
            }
            addMenuProvider(object : MenuProvider {
                override fun onCreateMenu(menu: Menu, inflater: MenuInflater) {
                    inflater.inflate(R.menu.library_actions, menu)
                    onPrepareMenu(menu)
                }
                override fun onPrepareMenu(menu: Menu) {
                    menu.findItem(R.id.actionSearch)?.isVisible = librarySelected
                }
                override fun onMenuItemSelected(item: MenuItem): Boolean {
                    if (item.itemId != R.id.actionSearch) return false
                    binding.toolbarLayout.startSearchMode(listener)
                    return true
                }
            })
            if (query.isNotEmpty()) binding.toolbarLayout.startSearchMode(listener)
        }
        override fun onDestinationSelected(listener: (Int) -> Unit) {
            binding.bottomNavigation.setOnItemSelectedListener { item ->
                listener(item.itemId)
                // Editor opens a separate activity. Keep the current destination checked.
                item.itemId != R.id.navEditor
            }
        }
        override fun selectDestination(id: Int) { binding.bottomNavigation.selectedItemId = id }
    }
}
