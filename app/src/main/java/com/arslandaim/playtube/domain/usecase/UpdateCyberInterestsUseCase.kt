/*
 * PlayTube Project Original (2026)
 * arslandaim-hub (GitHub.com/arslandaim-hub)
 * Licenced Under GPL-3.0+
*/
package com.arslandaim.playtube.domain.usecase

import com.arslandaim.playtube.data.local.PreferencesManager
import com.arslandaim.playtube.domain.recommendation.CyberLearner
import com.arslandaim.playtube.domain.recommendation.CyberLexicon
import com.arslandaim.playtube.domain.repository.CyberInterestRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Wires real watch feedback into Deep Cyber Mode's learned sub-topic weights.
 * Called from PlayerViewModel.saveWatchProgress alongside the existing
 * UpdateUserInterestsUseCase call, so a watched video nudges whichever cyber
 * sub-topic it actually belongs to (if any — non-cyber videos are a no-op here).
 */
class UpdateCyberInterestsUseCase @Inject constructor(
    private val cyberInterestRepository: CyberInterestRepository,
    private val preferencesManager: PreferencesManager
) {
    suspend operator fun invoke(title: String, uploaderName: String, watchRatio: Float) {
        if (preferencesManager.isRecommendationsPaused.first() ||
            preferencesManager.isIncognitoMode.first()
        ) return

        val text = "$title $uploaderName"
        val match = CyberLexicon.matchSubTopic(text) ?: return // not cyber content, no-op

        val (subTopic, _) = match
        val delta = CyberLearner.learningDelta(baseWeight = 1.0f, watchRatio = watchRatio)
        if (delta > 0f) {
            cyberInterestRepository.updateWeight(subTopic, delta)
        }
    }
}
