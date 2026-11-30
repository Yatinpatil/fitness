package com.fittrack.data.repo

import androidx.room.withTransaction
import com.fittrack.data.db.AppDatabase
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.TemplateEntity
import com.fittrack.data.db.TemplateExerciseEntity
import com.fittrack.data.prefs.SettingsRepository
import com.fittrack.data.seed.ExerciseSeed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.time.Instant

class ProfileRepository(private val db: AppDatabase) {
    val profile: Flow<ProfileEntity?> = db.profileDao().observe()
    suspend fun get(): ProfileEntity? = db.profileDao().get()
    suspend fun require(): ProfileEntity = get() ?: ProfileEntity()
    suspend fun save(p: ProfileEntity) = db.profileDao().upsert(p.copy(updatedAt = Instant.now()))
    suspend fun update(transform: (ProfileEntity) -> ProfileEntity) = save(transform(require()))
}

class CatalogRepository(private val db: AppDatabase, private val settings: SettingsRepository) {
    private val dao = db.exerciseDao()

    val exercises: Flow<List<ExerciseEntity>> = dao.observeAll()
    val templates: Flow<List<TemplateEntity>> = db.templateDao().observeAll()
    val templateExercises: Flow<List<TemplateExerciseEntity>> = db.templateDao().observeAllExercises()

    /** Inserts/updates built-in exercises when the seed version changes, preserving favourites. */
    suspend fun ensureSeeded(force: Boolean = false) {
        val s = settings.get()
        if (!force && s.seedVersion >= ExerciseSeed.VERSION && dao.getAll().isNotEmpty()) return
        val existing = dao.getAll().associateBy { it.id }
        val merged = ExerciseSeed.all.map { seed ->
            val old = existing[seed.id]
            if (old != null && !old.isCustom) seed.copy(isFavorite = old.isFavorite, notes = old.notes) else seed
        }.filter { existing[it.id]?.isCustom != true }
        dao.upsertAll(merged)
        settings.update { it.copy(seedVersion = ExerciseSeed.VERSION) }
    }

    suspend fun all(): List<ExerciseEntity> = dao.getAll()
    suspend fun map(): Map<String, ExerciseEntity> = dao.getAll().associateBy { it.id }
    suspend fun get(id: String): ExerciseEntity? = dao.get(id)
    fun observe(id: String): Flow<ExerciseEntity?> = dao.observe(id)

    suspend fun toggleFavorite(id: String) {
        val e = dao.get(id) ?: return
        dao.setFavorite(id, !e.isFavorite)
    }

    suspend fun saveCustom(e: ExerciseEntity) = dao.upsert(e.copy(isCustom = true, updatedAt = Instant.now()))
    suspend fun deleteCustom(id: String) = dao.deleteCustom(id)

    // ------------------------------------------------------------- templates

    suspend fun getTemplate(id: String): Pair<TemplateEntity, List<TemplateExerciseEntity>>? {
        val t = db.templateDao().get(id) ?: return null
        return t to db.templateDao().getExercises(id)
    }

    suspend fun saveTemplate(t: TemplateEntity, items: List<TemplateExerciseEntity>) = db.withTransaction {
        db.templateDao().upsert(t.copy(updatedAt = Instant.now()))
        db.templateDao().deleteExercises(t.id)
        db.templateDao().insertExercises(items.mapIndexed { i, it -> it.copy(templateId = t.id, orderIndex = i) })
    }

    suspend fun deleteTemplate(id: String) = db.templateDao().delete(id)

    suspend fun templateCount(): Int = templates.first().size
}
