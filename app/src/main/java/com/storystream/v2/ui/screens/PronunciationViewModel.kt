package com.storystream.v2.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.storystream.v2.StoryStreamApplication
import com.storystream.v2.data.pronunciation.PronunciationRepository
import com.storystream.v2.domain.cleaning.PronunciationRule
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The global dictionary, or with a [bookId], the global rules together with that book's. */
class PronunciationViewModel(
    val bookId: String?,
    private val repository: PronunciationRepository,
) : ViewModel() {
    /** Null while loading. */
    val rules: StateFlow<List<PronunciationRule>?> =
        (if (bookId == null) repository.observeGlobalRules() else repository.observeRulesForBook(bookId))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun save(rule: PronunciationRule) {
        viewModelScope.launch { repository.saveRule(rule) }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { repository.toggleRule(id, enabled) }
    }

    fun delete(id: String) {
        viewModelScope.launch { repository.deleteRule(id) }
    }

    companion object {
        fun factory(bookId: String?): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                PronunciationViewModel(bookId, container.pronunciationRepository)
            }
        }
    }
}
