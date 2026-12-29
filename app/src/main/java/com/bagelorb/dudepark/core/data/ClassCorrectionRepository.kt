package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.ClassCorrectionDao
import com.bagelorb.dudepark.core.database.ClassCorrectionEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ClassCorrection
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The class corrections: there are few, so they are always read all at once. */
interface ClassCorrectionRepository {
    /** Adds a correction and returns it with its id; null if they can't be changed now. */
    suspend fun add(startMillis: Long, endMillis: Long, activityClass: ActivityClass): ClassCorrection?

    /** False if it wasn't deleted. */
    suspend fun delete(id: Long): Boolean

    /** Deletes every correction of some time between [startMillis] and [endMillis]; false if there was none. */
    suspend fun deleteOverlapping(startMillis: Long, endMillis: Long): Boolean

    /** All of them, the one made last at the end; emits again on each change. */
    fun observeAll(): Flow<List<ClassCorrection>>
}

class RoomClassCorrectionRepository(private val dao: ClassCorrectionDao, private val clock: Clock) : ClassCorrectionRepository {
    override suspend fun add(startMillis: Long, endMillis: Long, activityClass: ActivityClass): ClassCorrection {
        val correction = ClassCorrection(0, startMillis, endMillis, activityClass, clock.millis())
        return correction.copy(id = dao.insert(correction.toEntity()))
    }

    override suspend fun delete(id: Long): Boolean = dao.delete(id) > 0

    override suspend fun deleteOverlapping(startMillis: Long, endMillis: Long): Boolean = dao.deleteOverlapping(startMillis, endMillis) > 0

    override fun observeAll(): Flow<List<ClassCorrection>> =
        dao.observeAll().map { rows -> rows.mapNotNull(ClassCorrectionEntity::toModel) }
}
