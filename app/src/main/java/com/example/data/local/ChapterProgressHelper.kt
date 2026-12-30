package com.example.data.local

data class BookChapterSummary(
    val chapterName: String,
    val tasks: List<StudyTaskEntity>,
    val minWeek: Int,
    val maxWeek: Int,
    val completedCount: Int,
    val teacherCoveredCount: Int
) {
    val totalCount: Int get() = tasks.size
    val isAllTeacherCovered: Boolean get() = totalCount > 0 && teacherCoveredCount == totalCount
    val isPartiallyTeacherCovered: Boolean get() = teacherCoveredCount in 1 until totalCount
}

object ChapterProgressHelper {
    const val MAX_TEACHER_TOPICS_LEN = 2000

    /**
     * Groups a book's study sessions by trimmed chapterName, preserving curriculum order
     * (earliest weekNumber first, then task id).
     */
    fun groupTasksByChapter(tasks: List<StudyTaskEntity>): List<BookChapterSummary> {
        if (tasks.isEmpty()) return emptyList()
        val ordered = tasks.sortedWith(compareBy<StudyTaskEntity> { it.weekNumber }.thenBy { it.id })
        val grouped = LinkedHashMap<String, MutableList<StudyTaskEntity>>()
        for (task in ordered) {
            val key = task.chapterName.trim().ifBlank { "General" }
            grouped.getOrPut(key) { mutableListOf() }.add(task)
        }
        return grouped.entries.map { (name, chapterTasks) ->
            val minW = chapterTasks.minOf { it.weekNumber }
            val maxW = chapterTasks.maxOf { it.weekNumber }
            val completed = chapterTasks.count { it.isCompleted }
            val covered = chapterTasks.count { it.teacherCovered }
            BookChapterSummary(
                chapterName = name,
                tasks = chapterTasks,
                minWeek = minW,
                maxWeek = maxW,
                completedCount = completed,
                teacherCoveredCount = covered
            )
        }.sortedWith(compareBy<BookChapterSummary> { it.minWeek }.thenBy { it.tasks.first().id })
    }

    /**
     * Formats distinct teacher-covered chapter names for StudyBookEntity.teacherCoveredTopics
     * and Firestore rules (<= 2000 characters).
     */
    fun buildTeacherCoveredTopicsSummary(
        tasks: List<StudyTaskEntity>,
        maxLen: Int = MAX_TEACHER_TOPICS_LEN
    ): String {
        val chapters = groupTasksByChapter(tasks)
            .filter { it.teacherCoveredCount > 0 }
            .map { it.chapterName.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        if (chapters.isEmpty()) return ""
        val joined = chapters.joinToString(", ")
        return if (joined.length <= maxLen) joined else joined.take(maxLen).trimEnd(',', ' ')
    }

    /**
     * Reassigns the book's own existing sorted week slots so teacher-covered tasks come first
     * while preserving each task's completion status, exam score, AI explanation, and relative
     * order inside its group. Keeps assignedTerm when restricted to a single term; otherwise
     * updates term to match the reassigned week.
     */
    fun prioritizeTeacherCoveredTasks(
        tasks: List<StudyTaskEntity>,
        totalWeeks: Int,
        numberOfTerms: Int,
        assignedTerm: String
    ): List<StudyTaskEntity> {
        if (tasks.size <= 1) return tasks
        val sortedByWeek = tasks.sortedWith(compareBy<StudyTaskEntity> { it.weekNumber }.thenBy { it.id })
        val weekSlots = sortedByWeek.map { it.weekNumber }
        val reordered = sortedByWeek.sortedWith(
            compareByDescending<StudyTaskEntity> { it.teacherCovered }
                .thenBy { it.weekNumber }
                .thenBy { it.id }
        )
        val cleanAssigned = assignedTerm.trim().uppercase()
        val keepFixedTerm = cleanAssigned in setOf("TERM_1", "TERM_2", "TERM_3", "TERM_4")
        return reordered.mapIndexed { index, task ->
            val newWeek = weekSlots[index]
            val newTerm = if (keepFixedTerm) {
                cleanAssigned
            } else {
                inferTermForWeek(newWeek, totalWeeks, numberOfTerms)
            }
            if (task.weekNumber == newWeek && task.term == newTerm) {
                task
            } else {
                task.copy(weekNumber = newWeek, term = newTerm)
            }
        }
    }
}
