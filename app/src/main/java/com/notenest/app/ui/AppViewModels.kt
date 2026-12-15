package com.notenest.app.ui

import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.notenest.app.NoteNestApp
import com.notenest.app.ui.browser.BrowserViewModel
import com.notenest.app.ui.note.NoteViewModel
import com.notenest.app.ui.search.SearchViewModel
import com.notenest.app.ui.tags.TagsViewModel

object AppViewModels {
    val Factory = viewModelFactory {
        initializer {
            val c = app().container
            BrowserViewModel(c.repository, c.settings, createSavedStateHandle())
        }
        initializer { NoteViewModel(app().container, createSavedStateHandle()) }
        initializer { TagsViewModel(app().container.repository) }
        initializer { SearchViewModel(app().container.repository) }
    }

    private fun CreationExtras.app(): NoteNestApp = this[APPLICATION_KEY] as NoteNestApp
}
