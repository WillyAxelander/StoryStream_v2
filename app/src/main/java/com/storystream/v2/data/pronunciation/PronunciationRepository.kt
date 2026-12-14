package com.storystream.v2.data.pronunciation

import com.storystream.v2.data.db.PronunciationRuleDao
import com.storystream.v2.data.db.PronunciationRuleEntity
import com.storystream.v2.domain.cleaning.PronunciationRule
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PronunciationRepository(private val dao: PronunciationRuleDao) {

    fun observeGlobalRules(): Flow<List<PronunciationRule>> =
        dao.observeGlobalRules().map { rules -> rules.map { it.toRule() } }

    /** Global rules and the book's own, in the order they apply. */
    fun observeRulesForBook(bookId: String): Flow<List<PronunciationRule>> =
        dao.observeRulesForBook(bookId).map { rules -> rules.map { it.toRule() } }

    /** A null [bookId] gives the global rules only. */
    suspend fun getEnabledRules(bookId: String? = null): List<PronunciationRule> =
        dao.getEnabledRulesForBook(bookId).map { it.toRule() }

    /** Adds a rule with an empty ID, or else updates the one with its ID. A blank pattern is ignored. */
    suspend fun saveRule(rule: PronunciationRule) {
        if (rule.pattern.isBlank()) return
        val isNew = rule.id.isEmpty()
        dao.upsert(
            PronunciationRuleEntity(
                id = if (isNew) UUID.randomUUID().toString() else rule.id,
                bookId = rule.bookId,
                pattern = rule.pattern,
                replacement = rule.replacement,
                isRegex = rule.isRegex,
                ignoreCase = rule.ignoreCase,
                wholeWord = rule.wholeWord,
                isEnabled = rule.isEnabled,
                createdAt = if (isNew) System.currentTimeMillis() else rule.createdAt,
            ),
        )
    }

    suspend fun toggleRule(id: String, enabled: Boolean) = dao.setEnabled(id, enabled)

    suspend fun deleteRule(id: String) = dao.deleteById(id)

    private fun PronunciationRuleEntity.toRule() = PronunciationRule(
        id = id,
        bookId = bookId,
        pattern = pattern,
        replacement = replacement,
        isRegex = isRegex,
        ignoreCase = ignoreCase,
        wholeWord = wholeWord,
        isEnabled = isEnabled,
        createdAt = createdAt,
    )
}
