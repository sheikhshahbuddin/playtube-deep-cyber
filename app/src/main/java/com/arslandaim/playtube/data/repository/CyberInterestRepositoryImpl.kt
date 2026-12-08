/*
 * PlayTube Project Original (2026)
 * arslandaim-hub (GitHub.com/arslandaim-hub)
 * Licenced Under GPL-3.0+
*/
package com.arslandaim.playtube.data.repository

import com.arslandaim.playtube.data.local.CyberInterestDao
import com.arslandaim.playtube.data.local.CyberInterestEntity
import com.arslandaim.playtube.domain.recommendation.CyberSubTopic
import com.arslandaim.playtube.domain.repository.CyberInterestRepository
import javax.inject.Inject

class CyberInterestRepositoryImpl @Inject constructor(
    private val cyberInterestDao: CyberInterestDao
) : CyberInterestRepository {

    override suspend fun getWeights(): Map<CyberSubTopic, Float> {
        return cyberInterestDao.getAll().mapNotNull { entity ->
            try {
                CyberSubTopic.valueOf(entity.subtopic) to entity.weight
            } catch (e: IllegalArgumentException) {
                // Stale/renamed enum entry from an older build — skip rather than crash.
                null
            }
        }.toMap()
    }

    override suspend fun updateWeight(subtopic: CyberSubTopic, delta: Float) {
        val existing = cyberInterestDao.getInterest(subtopic.name)
        val newWeight = ((existing?.weight ?: 0f) + delta).coerceIn(0f, 20f)
        cyberInterestDao.insertOrUpdate(CyberInterestEntity(subtopic.name, newWeight))
    }

    override suspend fun applyDecay(decayFactor: Float) {
        cyberInterestDao.applyDecay(decayFactor)
    }

    override suspend fun clearAll() {
        cyberInterestDao.clearInterests()
    }
}
