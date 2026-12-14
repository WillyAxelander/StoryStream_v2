package com.storystream.v2.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Global rules come first, then the book's own, each oldest first. That is the order they apply in. */
private const val RULE_ORDER = "ORDER BY CASE WHEN bookId IS NULL THEN 0 ELSE 1 END, createdAt ASC"

@Dao
interface PronunciationRuleDao {

    @Query("SELECT * FROM pronunciation_rules WHERE bookId IS NULL ORDER BY createdAt ASC")
    fun observeGlobalRules(): Flow<List<PronunciationRuleEntity>>

    @Query("SELECT * FROM pronunciation_rules WHERE bookId IS NULL OR bookId = :bookId $RULE_ORDER")
    fun observeRulesForBook(bookId: String): Flow<List<PronunciationRuleEntity>>

    /** A null [bookId] matches no book rule, leaving the global ones. */
    @Query(
        "SELECT * FROM pronunciation_rules WHERE isEnabled = 1 AND (bookId IS NULL OR bookId = :bookId) " +
            RULE_ORDER,
    )
    suspend fun getEnabledRulesForBook(bookId: String?): List<PronunciationRuleEntity>

    @Upsert
    suspend fun upsert(rule: PronunciationRuleEntity)

    @Query("UPDATE pronunciation_rules SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM pronunciation_rules WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM pronunciation_rules WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: String)
}
