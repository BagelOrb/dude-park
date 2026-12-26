package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.ClassCorrectionRepository
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ClassCorrection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [ClassCorrectionRepository]; ids count up from 1. */
class FakeClassCorrectionRepository : ClassCorrectionRepository {
    private val corrections = MutableStateFlow<List<ClassCorrection>>(emptyList())
    private var lastId = 0L

    val stored: List<ClassCorrection> get() = corrections.value

    override suspend fun add(startMillis: Long, endMillis: Long, activityClass: ActivityClass): ClassCorrection {
        val correction = ClassCorrection(++lastId, startMillis, endMillis, activityClass, createdMillis = lastId)
        corrections.update { it + correction }
        return correction
    }

    override suspend fun delete(id: Long): Boolean = deleteIf { it.id == id }

    override suspend fun deleteOverlapping(startMillis: Long, endMillis: Long): Boolean =
        deleteIf { it.startMillis < endMillis && it.endMillis > startMillis }

    private fun deleteIf(isGone: (ClassCorrection) -> Boolean): Boolean {
        if (stored.none(isGone)) return false
        corrections.update { it.filterNot(isGone) }
        return true
    }

    override fun observeAll(): Flow<List<ClassCorrection>> = corrections
}
