package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SpotPhotoDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: SpotPhotoEntity)

    @Query("DELETE FROM spot_photos WHERE kind = :kind AND spot_id = :spotId")
    suspend fun delete(kind: String, spotId: Long)

    @Query("SELECT photo FROM spot_photos WHERE kind = :kind AND spot_id = :spotId")
    fun observe(kind: String, spotId: Long): Flow<ByteArray?>

    @Query("SELECT photo FROM spot_photos WHERE kind = :kind AND spot_id = :spotId")
    suspend fun get(kind: String, spotId: Long): ByteArray?

    @Query("SELECT EXISTS (SELECT 1 FROM spot_photos WHERE kind = :kind AND spot_id = :spotId)")
    suspend fun has(kind: String, spotId: Long): Boolean

    /** The spots of this kind that have one. */
    @Query("SELECT spot_id FROM spot_photos WHERE kind = :kind")
    fun observeIds(kind: String): Flow<List<Long>>

    /** Those of deleted parking marks: they stay until a deletion can't be undone any more. */
    @Query("DELETE FROM spot_photos WHERE kind = 'MARK' AND spot_id NOT IN (SELECT id FROM parking_marks)")
    suspend fun deleteOfDeletedMarks()
}
