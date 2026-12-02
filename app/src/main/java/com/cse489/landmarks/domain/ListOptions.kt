package com.cse489.landmarks.domain

import com.cse489.landmarks.data.local.LandmarkEntity

enum class SortOrder { SCORE_DESC, SCORE_ASC }

/** Filter by minimum score, then sort by score. Ties are broken by title so the order is stable. */
fun List<LandmarkEntity>.applyListOptions(minScore: Double, order: SortOrder): List<LandmarkEntity> {
    val filtered = filter { it.score >= minScore }
    val byScore = when (order) {
        SortOrder.SCORE_DESC -> compareByDescending<LandmarkEntity> { it.score }
        SortOrder.SCORE_ASC -> compareBy<LandmarkEntity> { it.score }
    }
    return filtered.sortedWith(byScore.thenBy { it.title.lowercase() })
}
