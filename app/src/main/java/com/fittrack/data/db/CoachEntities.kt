@file:UseSerializers(InstantSerializer::class)

package com.fittrack.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.fittrack.domain.coach.CoachRole
import com.fittrack.domain.coach.CoachTask
import com.fittrack.domain.coach.FailureKind
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.Instant

@Serializable
@Entity(tableName = "coach_conversation", indices = [Index("updatedAt")])
data class CoachConversationEntity(
    @PrimaryKey val id: String = newId(),
    val title: String,
    val createdAt: Instant = Instant.now(),
    val updatedAt: Instant = Instant.now(),
)

@Serializable
@Entity(
    tableName = "coach_message",
    foreignKeys = [ForeignKey(
        entity = CoachConversationEntity::class, parentColumns = ["id"], childColumns = ["conversationId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("conversationId"), Index("createdAt")],
)
data class CoachMessageEntity(
    @PrimaryKey val id: String = newId(),
    val conversationId: String,
    val role: CoachRole,
    val task: CoachTask = CoachTask.ANSWER,
    /** What the person typed, the coach's reply text, or the app notice. */
    val text: String,
    /** The model's full JSON reply, kept so proposals can be re-validated when shown. */
    val rawJson: String? = null,
    /** JSON object: "P1" → planned workout id, as shown to the model for this reply. */
    val plannedRefsJson: String = "{}",
    /** [com.fittrack.domain.coach.ProposalStatus] names, one per proposal in [rawJson]. */
    val proposalStatus: List<String> = emptyList(),
    val failure: FailureKind? = null,
    val model: String? = null,
    val promptVersion: String? = null,
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    val cacheReadTokens: Long = 0,
    val cacheWriteTokens: Long = 0,
    val costUsd: Double = 0.0,
    val createdAt: Instant = Instant.now(),
)

/** Audit trail of every change the person applied from a coach proposal (spec §12.3). Kept when chats are deleted. */
@Serializable
@Entity(tableName = "coach_action", indices = [Index("appliedAt")])
data class CoachActionEntity(
    @PrimaryKey val id: String = newId(),
    val messageId: String,
    val proposalIndex: Int,
    val kind: String,
    val summary: String,
    /** Id of the record created or changed (planned workout, activity, metric…). */
    val recordId: String? = null,
    val model: String? = null,
    val promptVersion: String? = null,
    val appliedAt: Instant = Instant.now(),
)

/** One row per request that reached the API; drives the daily and monthly limits. Kept when chats are deleted. */
@Serializable
@Entity(tableName = "coach_usage", indices = [Index("at")])
data class CoachUsageEntity(
    @PrimaryKey val id: String = newId(),
    val at: Instant = Instant.now(),
    val model: String,
    val task: CoachTask,
    val ok: Boolean,
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    val cacheReadTokens: Long = 0,
    val cacheWriteTokens: Long = 0,
    val costUsd: Double = 0.0,
)

@Dao
interface CoachDao {
    @Query("SELECT * FROM coach_conversation ORDER BY updatedAt DESC")
    fun observeConversations(): Flow<List<CoachConversationEntity>>

    @Query("SELECT * FROM coach_conversation WHERE id = :id")
    suspend fun getConversation(id: String): CoachConversationEntity?

    @Upsert
    suspend fun upsertConversation(c: CoachConversationEntity)

    @Query("DELETE FROM coach_conversation WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("DELETE FROM coach_conversation")
    suspend fun deleteAllConversations()

    @Query("SELECT * FROM coach_message WHERE conversationId = :conversationId ORDER BY createdAt")
    fun observeMessages(conversationId: String): Flow<List<CoachMessageEntity>>

    @Query("SELECT * FROM coach_message WHERE conversationId = :conversationId ORDER BY createdAt")
    suspend fun getMessages(conversationId: String): List<CoachMessageEntity>

    @Query("SELECT * FROM coach_message WHERE id = :id")
    suspend fun getMessage(id: String): CoachMessageEntity?

    @Insert
    suspend fun insertMessage(m: CoachMessageEntity)

    @Update
    suspend fun updateMessage(m: CoachMessageEntity)

    @Query("DELETE FROM coach_message WHERE id = :id")
    suspend fun deleteMessage(id: String)

    @Insert
    suspend fun insertAction(a: CoachActionEntity)

    @Insert
    suspend fun insertUsage(u: CoachUsageEntity)

    @Query("SELECT COUNT(*) FROM coach_usage WHERE at >= :since")
    fun observeRequestsSince(since: Instant): Flow<Int>

    @Query("SELECT COUNT(*) FROM coach_usage WHERE at >= :since")
    suspend fun requestsSince(since: Instant): Int

    @Query("SELECT COALESCE(SUM(costUsd), 0) FROM coach_usage WHERE at >= :since")
    fun observeCostSince(since: Instant): Flow<Double>

    @Query("SELECT COALESCE(SUM(costUsd), 0) FROM coach_usage WHERE at >= :since")
    suspend fun costSince(since: Instant): Double

    // backup
    @Query("SELECT * FROM coach_conversation") suspend fun allConversations(): List<CoachConversationEntity>
    @Query("SELECT * FROM coach_message") suspend fun allMessages(): List<CoachMessageEntity>
    @Query("SELECT * FROM coach_action") suspend fun allActions(): List<CoachActionEntity>
    @Query("SELECT * FROM coach_usage") suspend fun allUsage(): List<CoachUsageEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertConversations(items: List<CoachConversationEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMessages(items: List<CoachMessageEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertActions(items: List<CoachActionEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertUsages(items: List<CoachUsageEntity>)
}
