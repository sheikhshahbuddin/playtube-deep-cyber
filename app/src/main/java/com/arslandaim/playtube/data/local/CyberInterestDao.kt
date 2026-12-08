/*
 * PlayTube Project Original (2026)
 * arslandaim-hub (GitHub.com/arslandaim-hub)
 * Licenced Under GPL-3.0+
*/
package com.arslandaim.playtube.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CyberInterestDao {
    @Query("SELECT * FROM cyber_interests")
    suspend fun getAll(): List<CyberInterestEntity>

    @Query("SELECT * FROM cyber_interests")
    fun getAllFlow(): Flow<List<CyberInterestEntity>>

    @Query("SELECT * FROM cyber_interests WHERE subtopic = :subtopic")
    suspend fun getInterest(subtopic: String): CyberInterestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(interest: CyberInterestEntity)

    @Query("UPDATE cyber_interests SET weight = weight * :decayFactor")
    suspend fun applyDecay(decayFactor: Float)

    @Query("DELETE FROM cyber_interests")
    suspend fun clearInterests()
}
