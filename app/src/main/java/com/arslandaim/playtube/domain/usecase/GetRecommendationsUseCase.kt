/*
 * PlayTube Project Original (2026)
 * arslandaim-hub (GitHub.com/arslandaim-hub)
 * Licenced Under GPL-3.0+
 *
 * DEEP CYBER MODE.
 * Rewired per Master Prompt section 4: candidates now come only from
 * CyberQueryBuilder-generated long-tail queries, a 2-depth related-video graph off
 * recent history, and the user's subscriptions — scored and gated entirely by
 * DeepCyberScorer. There is deliberately NO Trending fallback in this file anymore
 * (see INTEGRATION_NOTES.md for the one related, unaddressed gap in HomeViewModel).
*/
package com.arslandaim.playtube.domain.usecase

import com.arslandaim.playtube.data.local.PreferencesManager
import com.arslandaim.playtube.domain.model.SearchItem
import com.arslandaim.playtube.domain.model.VideoItem
import com.arslandaim.playtube.domain.recommendation.CyberCandidate
import com.arslandaim.playtube.domain.recommendation.CyberConfig
import com.arslandaim.playtube.domain.recommendation.CyberQueryBuilder
import com.arslandaim.playtube.domain.recommendation.DeepCyberScorer
import com.arslandaim.playtube.domain.repository.CyberInterestRepository
import com.arslandaim.playtube.domain.repository.LibraryRepository
import com.arslandaim.playtube.domain.repository.SearchRepository
import com.arslandaim.playtube.domain.repository.VideoRepository
import com.arslandaim.playtube.utils.AiContentDetector
import com.arslandaim.playtube.utils.VideoUtils
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import javax.inject.Inject

class GetRecommendationsUseCase @Inject constructor(
    private val searchRepository: SearchRepository,
    private val videoRepository: VideoRepository,
    private val libraryRepository: LibraryRepository,
    private val preferencesManager: PreferencesManager,
    private val cyberInterestRepository: CyberInterestRepository
) {
    private var cachedRecommendations: List<VideoItem>? = null
    private var lastFetchTime = 0L
    private val CACHE_DURATION = 5 * 60 * 1000 // 5 minutes

    companion object {
        private const val MIN_RESULTS_BEFORE_RELAXING = 15
        private const val TARGET_FEED_SIZE = 60
        private const val QUERY_COUNT = 7
        private const val RELATED_GRAPH_SEEDS = 2
        private const val RELATED_GRAPH_DEPTH2_SEEDS = 2
        private const val SUBSCRIPTION_SEEDS = 3
    }

    suspend operator fun invoke(forceRefresh: Boolean = false): Result<List<VideoItem>> = coroutineScope {
        if (!forceRefresh && cachedRecommendations != null && (System.currentTimeMillis() - lastFetchTime < CACHE_DURATION)) {
            return@coroutineScope Result.success(cachedRecommendations!!)
        }

        try {
            val watchHistory = libraryRepository.getRecentHistory(100)
            val subscriptions = libraryRepository.getSubscriptions().first()
            val profileWeights = cyberInterestRepository.getWeights()

            // 1. Candidate generation (a): cyber query-bank searches (NOT a bare "Cybersecurity" search)
            val queries = CyberQueryBuilder.buildQueries(profileWeights, QUERY_COUNT)
            val searchCandidates = mutableListOf<VideoItem>()
            queries.chunked(3).forEach { chunk ->
                val deferred = chunk.map { query ->
                    async {
                        try {
                            searchRepository.search(query).items
                                .filterIsInstance<SearchItem.Video>()
                                .map { it.video }
                        } catch (e: Exception) { emptyList() }
                    }
                }
                searchCandidates.addAll(deferred.awaitAll().flatten())
            }

            // 2. Candidate generation (b): related-video graph, 2 depth, off recent history
            val relatedCandidates = mutableListOf<VideoItem>()
            val depth1Seeds = watchHistory.take(RELATED_GRAPH_SEEDS).map { it.videoId }
            val depth1Deferred = depth1Seeds.map { videoId ->
                async {
                    try { videoRepository.getStreamBundle(videoId).relatedVideos } catch (e: Exception) { emptyList() }
                }
            }
            val depth1Related = depth1Deferred.awaitAll().flatten()
            relatedCandidates.addAll(depth1Related)

            val depth2Seeds = depth1Related.take(RELATED_GRAPH_DEPTH2_SEEDS).map { it.id }
            val depth2Deferred = depth2Seeds.map { videoId ->
                async {
                    try { videoRepository.getStreamBundle(videoId).relatedVideos } catch (e: Exception) { emptyList() }
                }
            }
            relatedCandidates.addAll(depth2Deferred.awaitAll().flatten())

            // 3. Candidate generation (c): subscriptions. No separate "is this a cyber channel"
            // classifier is needed — every candidate still has to clear the hard cyber gate in
            // DeepCyberScorer below, so non-cyber subscriptions simply contribute nothing.
            val subscriptionCandidates = mutableListOf<VideoItem>()
            if (subscriptions.isNotEmpty()) {
                val subDeferred = subscriptions.shuffled().take(SUBSCRIPTION_SEEDS).map { sub ->
                    async {
                        try {
                            val channelUrl = if (sub.channelId.startsWith("http")) {
                                sub.channelId
                            } else {
                                "https://www.youtube.com/channel/${sub.channelId}"
                            }
                            videoRepository.getChannelDetails(channelUrl).videos
                        } catch (e: Exception) { emptyList() }
                    }
                }
                subscriptionCandidates.addAll(subDeferred.awaitAll().flatten())
            }

            // 4. Merge + base filtering (watched / blacklisted / AI / shorts / live)
            val watchedIds = watchHistory.map { it.videoId }.toSet()
            val blacklistedEntities = libraryRepository.getBlacklistStatic()
            val blacklistedIds = blacklistedEntities.map { it.id }.toSet()
            val isBlockAiEnabled = preferencesManager.isBlockAiContentEnabled.first()

            fun isAllowed(video: VideoItem): Boolean {
                if (video.id in watchedIds) return false
                if (video.id in blacklistedIds) return false
                if (video.uploaderName in blacklistedIds) return false
                if (video.uploaderUrl != null && video.uploaderUrl in blacklistedIds) return false
                if (isBlockAiEnabled && AiContentDetector.isAiContent(video)) return false
                if (VideoUtils.isShort(video)) return false
                if (video.isLive) return false
                return true
            }

            val candidatePool = (searchCandidates + relatedCandidates + subscriptionCandidates)
                .distinctBy { it.id }
                .filter { isAllowed(it) }

            // 5. Scoring: STRICT first; only relax if genuinely sparse (per master prompt,
            // Trending is NEVER used to top this up in Deep Cyber Mode).
            fun ageDaysOf(video: VideoItem): Float {
                val effectiveTimestamp = video.rawUploadDate ?: parseUploadDate(video.uploadDate)
                val ageMs = (System.currentTimeMillis() - effectiveTimestamp).coerceAtLeast(0L)
                return ageMs / (1000f * 60 * 60 * 24)
            }

            var ranked: List<CyberCandidate> = DeepCyberScorer.rank(
                candidatePool, ::ageDaysOf, CyberConfig.STRICT, profileWeights
            )
            if (ranked.size < MIN_RESULTS_BEFORE_RELAXING) {
                ranked = DeepCyberScorer.rank(
                    candidatePool, ::ageDaysOf, CyberConfig.RELAXED, profileWeights
                )
            }

            // 6. 60% deep research/exploits : 25% documentary & case stories : 15% foundational
            val finalRecommendations = interleaveMix(ranked, TARGET_FEED_SIZE).map { it.video }

            cachedRecommendations = finalRecommendations
            lastFetchTime = System.currentTimeMillis()
            Result.success(finalRecommendations)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Interleaves ranked candidates to roughly 60% research, 25% documentary, 15% foundational. */
    private fun interleaveMix(ranked: List<CyberCandidate>, targetCount: Int): List<CyberCandidate> {
        if (ranked.isEmpty()) return emptyList()
        val documentary = ArrayDeque(ranked.filter { it.isDocumentaryStyle && !it.isFoundational })
        val foundational = ArrayDeque(ranked.filter { it.isFoundational })
        val research = ArrayDeque(ranked.filter { !it.isDocumentaryStyle && !it.isFoundational })

        // 20-slot cycle approximating 60/25/15, shuffled once so the pattern isn't blocky.
        val cycle = (List(12) { 'R' } + List(5) { 'D' } + List(3) { 'F' }).shuffled()

        val out = ArrayList<CyberCandidate>(minOf(targetCount, ranked.size))
        var idx = 0
        while (out.size < targetCount && (research.isNotEmpty() || documentary.isNotEmpty() || foundational.isNotEmpty())) {
            val want = cycle[idx % cycle.size]
            val picked = when (want) {
                'R' -> research.removeFirstOrNull() ?: documentary.removeFirstOrNull() ?: foundational.removeFirstOrNull()
                'D' -> documentary.removeFirstOrNull() ?: research.removeFirstOrNull() ?: foundational.removeFirstOrNull()
                else -> foundational.removeFirstOrNull() ?: research.removeFirstOrNull() ?: documentary.removeFirstOrNull()
            }
            if (picked != null) out.add(picked)
            idx++
        }
        return out
    }

    private fun parseUploadDate(dateStr: String?): Long {
        if (dateStr == null) return System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val dayMs = 24L * 60 * 60 * 1000
        return try {
            when {
                dateStr.contains("hour", ignoreCase = true) -> now - (dayMs / 24)
                dateStr.contains("day", ignoreCase = true) -> {
                    val days = dateStr.filter { it.isDigit() }.toIntOrNull() ?: 1
                    now - (days * dayMs)
                }
                dateStr.contains("week", ignoreCase = true) -> {
                    val weeks = dateStr.filter { it.isDigit() }.toIntOrNull() ?: 1
                    now - (weeks * 7 * dayMs)
                }
                dateStr.contains("month", ignoreCase = true) -> {
                    val months = dateStr.filter { it.isDigit() }.toIntOrNull() ?: 1
                    now - (months * 30 * dayMs)
                }
                dateStr.contains("year", ignoreCase = true) -> {
                    val years = dateStr.filter { it.isDigit() }.toIntOrNull() ?: 1
                    now - (years * 365 * dayMs)
                }
                else -> now
            }
        } catch (e: Exception) {
            now
        }
    }
}
