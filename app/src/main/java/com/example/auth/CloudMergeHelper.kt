package com.example.auth

import com.example.data.local.CoachMessageEntity
import com.example.data.local.FlashcardEntity
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity

data class PlanMetaMergeResult(
    val metaToRestore: StudyPlanMetaEntity? = null,
    val metaToUpload: StudyPlanMetaEntity? = null
)

data class BooksMergeResult(
    val booksToRestoreLocally: List<StudyBookEntity> = emptyList(),
    val booksToUploadToCloud: List<StudyBookEntity> = emptyList()
)

data class TasksMergeResult(
    val tasksToRestoreLocally: List<StudyTaskEntity> = emptyList(),
    val tasksToUploadToCloud: List<StudyTaskEntity> = emptyList()
)

data class GenericMergeResult<T>(
    val toRestoreLocally: List<T> = emptyList(),
    val toUploadToCloud: List<T> = emptyList()
)

/**
 * Pure two-way merge helpers used by FirestoreAppDataSync so that neither app updates
 * nor reinstalls ever skip unsynced local data or drop cloud records when both sides
 * are non-empty.
 */
object CloudMergeHelper {

    fun mergePlanMeta(
        local: StudyPlanMetaEntity?,
        cloud: StudyPlanMetaEntity?
    ): PlanMetaMergeResult = when {
        local == null && cloud != null -> PlanMetaMergeResult(metaToRestore = cloud)
        local != null && cloud == null -> PlanMetaMergeResult(metaToUpload = local)
        local != null && cloud != null -> when {
            cloud.lastUpdatedMs > local.lastUpdatedMs -> PlanMetaMergeResult(metaToRestore = cloud)
            local.lastUpdatedMs > cloud.lastUpdatedMs -> PlanMetaMergeResult(metaToUpload = local)
            local.yearTitle != cloud.yearTitle ||
                local.strategySummary != cloud.strategySummary ||
                local.totalWeeks != cloud.totalWeeks ||
                local.targetHoursPerWeek != cloud.targetHoursPerWeek -> {
                PlanMetaMergeResult(metaToUpload = local)
            }
            else -> PlanMetaMergeResult()
        }
        else -> PlanMetaMergeResult()
    }

    fun mergeBooks(
        localBooks: List<StudyBookEntity>,
        cloudBooks: List<StudyBookEntity>
    ): BooksMergeResult {
        val localById = localBooks.associateBy { it.id }
        val cloudById = cloudBooks.associateBy { it.id }

        val toRestore = mutableListOf<StudyBookEntity>()
        val toUpload = mutableListOf<StudyBookEntity>()

        for (cloudBook in cloudBooks) {
            val local = localById[cloudBook.id]
            if (local == null) {
                toRestore.add(cloudBook)
            } else {
                val mergedTopics = mergeCommaTopics(local.teacherCoveredTopics, cloudBook.teacherCoveredTopics)
                val mergedTerm = if (local.assignedTerm != "ALL") local.assignedTerm else cloudBook.assignedTerm
                val mergedBook = local.copy(
                    assignedTerm = mergedTerm,
                    teacherCoveredTopics = mergedTopics
                )
                if (mergedBook.assignedTerm != local.assignedTerm ||
                    mergedBook.teacherCoveredTopics != local.teacherCoveredTopics
                ) {
                    toRestore.add(mergedBook)
                }
                if (mergedBook.assignedTerm != cloudBook.assignedTerm ||
                    mergedBook.teacherCoveredTopics != cloudBook.teacherCoveredTopics ||
                    mergedBook.title != cloudBook.title ||
                    mergedBook.summary != cloudBook.summary ||
                    mergedBook.chapterCount != cloudBook.chapterCount
                ) {
                    toUpload.add(mergedBook)
                }
            }
        }

        for (localBook in localBooks) {
            if (!cloudById.containsKey(localBook.id)) {
                toUpload.add(localBook)
            }
        }

        return BooksMergeResult(
            booksToRestoreLocally = toRestore,
            booksToUploadToCloud = toUpload
        )
    }

    fun mergeTasks(
        localTasks: List<StudyTaskEntity>,
        cloudTasks: List<StudyTaskEntity>,
        validBookIds: Set<Long>
    ): TasksMergeResult {
        val localById = localTasks.associateBy { it.id }
        val cloudById = cloudTasks.associateBy { it.id }

        val toRestore = mutableListOf<StudyTaskEntity>()
        val toUpload = mutableListOf<StudyTaskEntity>()

        for (cloudTask in cloudTasks) {
            if (cloudTask.bookId !in validBookIds) continue
            val local = localById[cloudTask.id]
            if (local == null) {
                toRestore.add(cloudTask)
            } else {
                val mergedExplanation = when {
                    !local.aiExplanation.isNullOrBlank() -> local.aiExplanation
                    !cloudTask.aiExplanation.isNullOrBlank() -> cloudTask.aiExplanation
                    else -> null
                }
                val merged = local.copy(
                    isCompleted = local.isCompleted || cloudTask.isCompleted,
                    examPassed = local.examPassed || cloudTask.examPassed,
                    lastExamScorePercent = maxOf(local.lastExamScorePercent, cloudTask.lastExamScorePercent),
                    teacherCovered = local.teacherCovered || cloudTask.teacherCovered,
                    aiExplanation = mergedExplanation
                )
                val localChanged = merged.isCompleted != local.isCompleted ||
                    merged.examPassed != local.examPassed ||
                    merged.lastExamScorePercent != local.lastExamScorePercent ||
                    merged.teacherCovered != local.teacherCovered ||
                    merged.aiExplanation != local.aiExplanation
                if (localChanged) {
                    toRestore.add(merged)
                }
                val cloudDiffers = merged.isCompleted != cloudTask.isCompleted ||
                    merged.examPassed != cloudTask.examPassed ||
                    merged.lastExamScorePercent != cloudTask.lastExamScorePercent ||
                    merged.teacherCovered != cloudTask.teacherCovered ||
                    merged.aiExplanation != cloudTask.aiExplanation ||
                    merged.weekNumber != cloudTask.weekNumber ||
                    merged.term != cloudTask.term ||
                    merged.title != cloudTask.title ||
                    merged.chapterName != cloudTask.chapterName ||
                    merged.description != cloudTask.description ||
                    merged.estimatedMinutes != cloudTask.estimatedMinutes
                if (cloudDiffers) {
                    toUpload.add(merged)
                }
            }
        }

        for (localTask in localTasks) {
            if (localTask.bookId in validBookIds && !cloudById.containsKey(localTask.id)) {
                toUpload.add(localTask)
            }
        }

        return TasksMergeResult(
            tasksToRestoreLocally = toRestore,
            tasksToUploadToCloud = toUpload
        )
    }

    fun mergeCoachMessages(
        localMessages: List<CoachMessageEntity>,
        cloudMessages: List<CoachMessageEntity>
    ): GenericMergeResult<CoachMessageEntity> {
        val localIds = localMessages.map { it.id }.toSet()
        val cloudIds = cloudMessages.map { it.id }.toSet()
        return GenericMergeResult(
            toRestoreLocally = cloudMessages.filter { it.id !in localIds },
            toUploadToCloud = localMessages.filter { it.id !in cloudIds && it.content.isNotBlank() }
        )
    }

    fun mergeFlashcards(
        localCards: List<FlashcardEntity>,
        cloudCards: List<FlashcardEntity>
    ): GenericMergeResult<FlashcardEntity> {
        val localById = localCards.associateBy { it.id }
        val cloudById = cloudCards.associateBy { it.id }
        val toRestore = mutableListOf<FlashcardEntity>()
        val toUpload = mutableListOf<FlashcardEntity>()

        for (cloud in cloudCards) {
            val local = localById[cloud.id]
            if (local == null) {
                toRestore.add(cloud)
            } else if (cloud.lastShownAtMs > local.lastShownAtMs) {
                toRestore.add(local.copy(lastShownAtMs = cloud.lastShownAtMs))
            } else if (local.lastShownAtMs > cloud.lastShownAtMs) {
                toUpload.add(local)
            }
        }
        for (local in localCards) {
            if (!cloudById.containsKey(local.id)) {
                toUpload.add(local)
            }
        }
        return GenericMergeResult(toRestoreLocally = toRestore, toUploadToCloud = toUpload)
    }

    private fun mergeCommaTopics(local: String, cloud: String): String {
        if (local.isBlank()) return cloud.trim().take(2000)
        if (cloud.isBlank()) return local.trim().take(2000)
        val merged = (local.split(",") + cloud.split(","))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
        return merged.joinToString(", ").take(2000).trimEnd(',', ' ')
    }
}
