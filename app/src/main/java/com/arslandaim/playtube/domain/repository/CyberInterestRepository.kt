/*
 * PlayTube Project Original (2026)
 * arslandaim-hub (GitHub.com/arslandaim-hub)
 * Licenced Under GPL-3.0+
*/
package com.arslandaim.playtube.domain.repository

import com.arslandaim.playtube.domain.recommendation.CyberSubTopic

/**
 * Persistence port for Deep Cyber Mode's learned sub-topic weights. The original
 * DeepCyberRecommender.kt artifact kept this in an in-memory map (lost on app restart);
 * this interface is the fix — see CyberInterestRepositoryImpl (backed by Room) and
 * INTEGRATION_NOTES.md.
 */
interface CyberInterestRepository {
    suspend fun getWeights(): Map<CyberSubTopic, Float>
    suspend fun updateWeight(subtopic: CyberSubTopic, delta: Float)
    suspend fun applyDecay(decayFactor: Float)
    suspend fun clearAll()
}
