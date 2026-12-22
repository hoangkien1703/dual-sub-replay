package com.kienhoang.dualsubreplay.data

internal typealias CloudCard = Pair<Long, SavedWord?>

internal fun mergeCard(
    local: CloudCard?,
    remote: CloudCard,
): CloudCard {
    if (local == null) return remote
    val newest =
        when {
            local.first > remote.first -> local
            local.first == remote.first && local.second == null -> local
            else -> remote
        }
    val word = newest.second ?: return newest
    val review = listOfNotNull(local.second, remote.second).maxBy { it.fsrsLastReviewAt }
    if (review.fsrsLastReviewAt <= word.fsrsLastReviewAt) return newest
    return newest.first to
        word.copy(
            fsrsLastReviewAt = review.fsrsLastReviewAt,
            fsrsReps = review.fsrsReps,
            fsrsLapses = review.fsrsLapses,
            fsrsDifficulty = review.fsrsDifficulty,
            fsrsStability = review.fsrsStability,
            intervalMs = review.intervalMs,
            dueAt = review.dueAt,
        )
}

internal suspend fun <S, R> syncWithConflictRetry(
    initialHead: S,
    maxAttempts: Int = 2,
    attempt: suspend (S) -> Pair<R?, S?>,
): R {
    var head = initialHead
    repeat(maxAttempts) {
        val (result, conflictHead) = attempt(head)
        if (result != null) return result
        head = conflictHead ?: error("Cloud sync returned neither result nor conflict snapshot")
    }
    error("Cloud sync conflict after $maxAttempts attempts")
}
