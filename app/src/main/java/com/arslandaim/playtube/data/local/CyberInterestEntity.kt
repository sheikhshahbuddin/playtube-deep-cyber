/*
 * PlayTube Project Original (2026)
 * arslandaim-hub (GitHub.com/arslandaim-hub)
 * Licenced Under GPL-3.0+
*/
package com.arslandaim.playtube.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Persisted per-sub-topic interest weight for Deep Cyber Mode. Kept in its own table
 * (mirrors the existing shorts_interests isolation pattern) so Deep Cyber learning never
 * mixes with the general NeuroEngine's free-text [UserInterestEntity] keywords.
 */
@Entity(tableName = "cyber_interests")
data class CyberInterestEntity(
    @PrimaryKey val subtopic: String,
    val weight: Float,
    val lastUpdated: Long = System.currentTimeMillis()
)
