package com.example

import com.example.data.ai.CoachPlanEditor
import com.example.data.ai.PlanEditAction
import com.example.data.ai.PlanEditOperation
import com.example.data.local.CoachMessageEntity
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoachPlanEditorUnitTest {

    private val sampleMeta = StudyPlanMetaEntity(
        yearTitle = "Grade 12 Science",
        strategySummary = "Balanced steady pacing.",
        totalWeeks = 20,
        targetHoursPerWeek = 10
    )

    private val physicsBook = StudyBookEntity(
        id = 1L,
        title = "Physics Core",
        subject = "Physics",
        fileName = "physics.pdf",
        fileSizeBytes = 1024L,
        pageCount = 120,
        summary = "Mechanics and optics",
        chapterCount = 8,
        accentKey = "cyan"
    )

    private val chemBook = StudyBookEntity(
        id = 2L,
        title = "Chemistry Guide",
        subject = "Chemistry",
        fileName = "chem.pdf",
        fileSizeBytes = 2048L,
        pageCount = 90,
        summary = "Organic chemistry",
        chapterCount = 6,
        accentKey = "mint"
    )

    private fun task(
        id: Long,
        book: StudyBookEntity = physicsBook,
        title: String = "Task $id",
        week: Int = 2,
        term: String = "TERM_1",
        mins: Int = 45,
        done: Boolean = false
    ) = StudyTaskEntity(
        id = id,
        bookId = book.id,
        bookTitle = book.title,
        subject = book.subject,
        accentKey = book.accentKey,
        title = title,
        chapterName = "Ch 1",
        description = "Study carefully",
        term = term,
        weekNumber = week,
        estimatedMinutes = mins,
        taskType = "LEARN",
        priority = "CORE",
        isCompleted = done
    )

    @Test
    fun `looksLikePlanEditIntent detects English and Arabic edit commands`() {
        assertTrue(CoachPlanEditor.looksLikePlanEditIntent("Move my Physics task to week 5"))
        assertTrue(CoachPlanEditor.looksLikePlanEditIntent("Add a 60 minute Chemistry review session"))
        assertTrue(CoachPlanEditor.looksLikePlanEditIntent("Mark task 3 as done"))
        assertTrue(CoachPlanEditor.looksLikePlanEditIntent("انقل جلسة الفيزياء للأسبوع 4"))
        assertTrue(CoachPlanEditor.looksLikePlanEditIntent("اضف مهمة مراجعة كيمياء"))
        assertTrue(CoachPlanEditor.looksLikePlanEditIntent("احذف المهمة المكررة"))
        assertFalse(CoachPlanEditor.looksLikePlanEditIntent("What is Newton's second law?"))
        assertFalse(CoachPlanEditor.looksLikePlanEditIntent("Quiz me on optics"))
        assertFalse(CoachPlanEditor.looksLikePlanEditIntent("hi"))
        // Confirmation follow-up when coach mentioned plan/task/week
        val priorWithPlan = listOf(CoachMessageEntity(role = "model", content = "Should I move this task to week 4?"))
        assertTrue(CoachPlanEditor.looksLikePlanEditIntent("yes", priorWithPlan))
        assertTrue(CoachPlanEditor.looksLikePlanEditIntent("تمام", priorWithPlan))
        val priorNoPlan = listOf(CoachMessageEntity(role = "model", content = "Ready for a quick physics question?"))
        assertFalse(CoachPlanEditor.looksLikePlanEditIntent("yes", priorNoPlan))
    }

    @Test
    fun `parsePlanEditDecision parses structured json accurately`() {
        val raw = """
            {
              "isPlanEditRequest": true,
              "replyMessage": "Done! Updated your plan.",
              "operations": [
                {
                  "action": "UPDATE_TASK",
                  "taskId": 10,
                  "weekNumber": 6,
                  "hasIsCompleted": true,
                  "isCompleted": true
                },
                {
                  "action": "ADD_TASK",
                  "subject": "Chemistry",
                  "title": "Organic Reactions Drill",
                  "weekNumber": 4,
                  "estimatedMinutes": 50,
                  "taskType": "PRACTICE",
                  "priority": "HIGH"
                }
              ]
            }
        """.trimIndent()

        val decision = CoachPlanEditor.parsePlanEditDecision(raw)
        assertTrue(decision.isPlanEditRequest)
        assertEquals("Done! Updated your plan.", decision.replyMessage)
        assertEquals(2, decision.operations.size)
        assertEquals(PlanEditAction.UPDATE_TASK, decision.operations[0].action)
        assertEquals(10L, decision.operations[0].taskId)
        assertEquals(true, decision.operations[0].isCompleted)
        assertEquals(PlanEditAction.ADD_TASK, decision.operations[1].action)
        assertEquals("Chemistry", decision.operations[1].subject)
        assertEquals(50, decision.operations[1].estimatedMinutes)
    }

    @Test
    fun `computePlanEditChanges applies meta add update move and delete safely`() {
        val t1 = task(1L, physicsBook, "Kinematics", week = 2)
        val t2 = task(2L, physicsBook, "Forces", week = 2)
        val t3 = task(3L, chemBook, "Atoms", week = 2)
        val t4 = task(4L, physicsBook, "Old Extra", week = 3)

        val ops = listOf(
            PlanEditOperation(action = PlanEditAction.UPDATE_PLAN_META, totalWeeks = 24, targetHoursPerWeek = 14),
            PlanEditOperation(
                action = PlanEditAction.ADD_TASK,
                subject = "Chemistry",
                title = "Acids & Bases",
                weekNumber = 99, // clamped to new totalWeeks = 24
                estimatedMinutes = 5, // clamped to 15
                taskType = "INVALID_TYPE", // defaults to LEARN
                priority = "CORE"
            ),
            PlanEditOperation(action = PlanEditAction.MOVE_WEEK_TASKS, fromWeek = 2, toWeek = 5, subject = "Physics"),
            PlanEditOperation(action = PlanEditAction.UPDATE_TASK, taskId = 3L, isCompleted = true, estimatedMinutes = 75),
            PlanEditOperation(action = PlanEditAction.DELETE_TASK, taskId = 4L),
            PlanEditOperation(action = PlanEditAction.UPDATE_TASK, taskId = 999L, title = "Ghost") // ignored
        )

        val plan = CoachPlanEditor.computePlanEditChanges(
            currentMeta = sampleMeta,
            books = listOf(physicsBook, chemBook),
            currentTasks = listOf(t1, t2, t3, t4),
            operations = ops
        )

        assertNotNull(plan.updatedMeta)
        assertEquals(24, plan.updatedMeta?.totalWeeks)
        assertEquals(14, plan.updatedMeta?.targetHoursPerWeek)

        assertEquals(1, plan.tasksToInsert.size)
        val inserted = plan.tasksToInsert.first()
        assertEquals(chemBook.id, inserted.bookId)
        assertEquals(24, inserted.weekNumber)
        assertEquals(15, inserted.estimatedMinutes)
        assertEquals("LEARN", inserted.taskType)

        assertEquals(listOf(4L), plan.taskIdsToDelete)
        assertEquals(3, plan.tasksToUpdate.size)
        assertTrue(plan.tasksToUpdate.first { it.id == 1L }.weekNumber == 5)
        assertTrue(plan.tasksToUpdate.first { it.id == 2L }.weekNumber == 5)
        assertTrue(plan.tasksToUpdate.first { it.id == 3L }.isCompleted)
        assertEquals(75, plan.tasksToUpdate.first { it.id == 3L }.estimatedMinutes)
        assertEquals(5, plan.changeSummaries.size)
    }

    @Test
    fun `computePlanEditChanges ignores add task when no books uploaded`() {
        val plan = CoachPlanEditor.computePlanEditChanges(
            currentMeta = null,
            books = emptyList(),
            currentTasks = emptyList(),
            operations = listOf(
                PlanEditOperation(action = PlanEditAction.ADD_TASK, title = "Orphan task", weekNumber = 1)
            )
        )
        assertNull(plan.updatedMeta)
        assertTrue(plan.tasksToInsert.isEmpty())
        assertTrue(plan.changeSummaries.isEmpty())
    }

    @Test
    fun `parsePlanEditDecision supports completionStatus enum and dailyStudyMinutes`() {
        val raw = """
            {
              "isPlanEditRequest": true,
              "replyMessage": "Updated completion and daily target.",
              "operations": [
                {
                  "action": "UPDATE_TASK",
                  "taskId": 7,
                  "completionStatus": "INCOMPLETE"
                },
                {
                  "action": "UPDATE_TASK",
                  "taskId": 8,
                  "completionStatus": "COMPLETED"
                },
                {
                  "action": "UPDATE_PLAN_META",
                  "dailyStudyMinutes": 180
                }
              ]
            }
        """.trimIndent()

        val decision = CoachPlanEditor.parsePlanEditDecision(raw)
        assertEquals(3, decision.operations.size)
        assertEquals(false, decision.operations[0].isCompleted)
        assertEquals(true, decision.operations[1].isCompleted)
        assertEquals(180, decision.operations[2].dailyStudyMinutes)
    }

    @Test
    fun `computePlanEditChanges resolves unique title fallback and updates dailyStudyMinutes`() {
        val t1 = task(1L, physicsBook, "Projectile Motion", week = 2)
        val t2 = task(2L, chemBook, "Chemical Bonding", week = 3)
        val plan = CoachPlanEditor.computePlanEditChanges(
            currentMeta = sampleMeta,
            books = listOf(physicsBook, chemBook),
            currentTasks = listOf(t1, t2),
            currentDailyStudyMinutes = 120,
            operations = listOf(
                PlanEditOperation(
                    action = PlanEditAction.UPDATE_TASK,
                    taskId = null,
                    title = "Projectile Motion",
                    isCompleted = true
                ),
                PlanEditOperation(
                    action = PlanEditAction.DELETE_TASK,
                    taskId = null,
                    title = "Bonding"
                ),
                PlanEditOperation(
                    action = PlanEditAction.UPDATE_PLAN_META,
                    dailyStudyMinutes = 180
                )
            )
        )
        assertEquals(180, plan.updatedDailyStudyMinutes)
        assertEquals(1, plan.tasksToUpdate.size)
        assertEquals(1L, plan.tasksToUpdate.first().id)
        assertTrue(plan.tasksToUpdate.first().isCompleted)
        assertEquals(listOf(2L), plan.taskIdsToDelete)
        assertEquals(3, plan.changeSummaries.size)
    }

    @Test
    fun `PlanEditDiff records before and after values and round-trips through JSON`() {
        val t1 = task(1L, physicsBook, "Kinematics", week = 2, mins = 45, done = false)
        val t2 = task(2L, chemBook, "Old Drill", week = 3, mins = 30, done = false)
        val plan = CoachPlanEditor.computePlanEditChanges(
            currentMeta = sampleMeta,
            books = listOf(physicsBook, chemBook),
            currentTasks = listOf(t1, t2),
            currentDailyStudyMinutes = 120,
            operations = listOf(
                PlanEditOperation(
                    action = PlanEditAction.UPDATE_PLAN_META,
                    dailyStudyMinutes = 210
                ),
                PlanEditOperation(
                    action = PlanEditAction.UPDATE_TASK,
                    taskId = 1L,
                    weekNumber = 5,
                    estimatedMinutes = 60,
                    isCompleted = true
                ),
                PlanEditOperation(
                    action = PlanEditAction.DELETE_TASK,
                    taskId = 2L
                ),
                PlanEditOperation(
                    action = PlanEditAction.ADD_TASK,
                    subject = "Physics",
                    title = "Optics Lab",
                    weekNumber = 6,
                    estimatedMinutes = 40
                )
            )
        )

        val json = plan.diff.toJson()
        val decoded = com.example.data.ai.PlanEditDiff.fromJson(json)
        assertNotNull(decoded)
        assertEquals(plan.diff.entries.size, decoded?.entries?.size)

        val goalEntry = decoded!!.entries.first { it.kind == com.example.data.ai.PlanDiffKind.DAILY_GOAL }
        assertTrue(goalEntry.fieldChanges.any { it.before == "2h/day" && it.after == "3h 30m/day" })

        val updatedEntry = decoded.entries.first { it.kind == com.example.data.ai.PlanDiffKind.UPDATED }
        assertTrue(updatedEntry.fieldChanges.any { it.label == "Week" && it.before == "W2" && it.after == "W5" })
        assertTrue(updatedEntry.fieldChanges.any { it.label == "Duration" && it.before == "45m" && it.after == "60m" })

        assertTrue(decoded.entries.any { it.kind == com.example.data.ai.PlanDiffKind.REMOVED && it.title == "Old Drill" })
        assertTrue(decoded.entries.any { it.kind == com.example.data.ai.PlanDiffKind.ADDED && it.title == "Optics Lab" })
    }
}
