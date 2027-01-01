package com.dip.attendify.domain

import com.dip.attendify.data.entity.SubmissionMode
import com.dip.attendify.data.entity.TaskEntity
import com.dip.attendify.data.entity.TaskStatus
import com.dip.attendify.data.entity.TaskType
import java.time.LocalDate
import kotlin.math.ceil

enum class TaskUrgency(val label: String, val sortOrder: Int) {
    OVERDUE("Overdue", 0),
    DUE_TODAY("Due today", 1),
    SUBMISSION_IMMINENT("Submission imminent", 2),
    DUE_SOON("Due soon", 3),
    UPCOMING("Upcoming", 4),
    NO_DUE_DATE("No due date", 5),
    DONE("Done", 6),
}

data class TermworkProgress(
    val subjectId: Int,
    val groupName: String,
    val doneCount: Int,
    val totalCount: Int,
) {
    val fraction: Float
        get() = if (totalCount == 0) 0f else doneCount.toFloat() / totalCount.toFloat()
}

object TaskScheduler {

    /**
     * Derives urgency automatically from due date, semester end date, and completion status.
     * Replaces manual priority so overdue, due-today, and semester-end submission crunches
     * surface naturally.
     */
    fun computeUrgency(
        task: TaskEntity,
        today: LocalDate = LocalDate.now(),
        semesterEndDate: LocalDate? = null,
    ): TaskUrgency {
        if (task.status == TaskStatus.DONE) return TaskUrgency.DONE
        val due = task.dueDate?.let { LocalDate.ofEpochDay(it) } ?: return TaskUrgency.NO_DUE_DATE

        return when {
            due.isBefore(today) -> TaskUrgency.OVERDUE
            due.isEqual(today) -> TaskUrgency.DUE_TODAY
            task.isClampedToSemEnd -> TaskUrgency.SUBMISSION_IMMINENT
            semesterEndDate != null &&
                !due.isBefore(semesterEndDate.minusDays(7)) &&
                !due.isAfter(semesterEndDate) -> TaskUrgency.SUBMISSION_IMMINENT
            !due.isAfter(today.plusDays(3)) -> TaskUrgency.DUE_SOON
            else -> TaskUrgency.UPCOMING
        }
    }

    /**
     * Clamps a computed due date to [semesterEndDate] so backlogged tasks never
     * silently schedule past the last working day of the semester.
     */
    fun clampDueDate(rawDueDate: LocalDate, semesterEndDate: LocalDate?): Pair<LocalDate, Boolean> {
        if (semesterEndDate == null) return rawDueDate to false
        return if (rawDueDate.isAfter(semesterEndDate)) {
            semesterEndDate to true
        } else {
            rawDueDate to false
        }
    }

    /**
     * Generates a numbered series of termwork tasks (e.g. "Experiment 1..N" or "Journal 1..N")
     * using either:
     * - [SubmissionMode.WEEKLY]: item i starts in week i-1 and is due in week i.
     * - [SubmissionMode.MIDTERM_ENDSEM]: first half due on [midtermDate], second half on [endsemDate].
     *
     * Any due date that would land after [semesterEndDate] is clamped to [semesterEndDate]
     * and flagged with [TaskEntity.isClampedToSemEnd] = true.
     */
    fun generateTermworkSeries(
        semesterId: Int,
        subjectId: Int,
        prefix: String,
        count: Int,
        taskType: TaskType = TaskType.LAB_REPORT,
        mode: SubmissionMode,
        firstSessionDate: LocalDate,
        midtermDate: LocalDate? = null,
        semesterEndDate: LocalDate,
        templateGroup: String = prefix.trim().ifBlank { "Termwork" },
    ): List<TaskEntity> {
        val safeCount = count.coerceIn(1, 30)
        val cleanPrefix = prefix.trim().ifBlank { "Experiment" }
        val splitIndex = ceil(safeCount / 2.0).toInt()
        val effectiveMidterm = midtermDate ?: firstSessionDate.plusWeeks((safeCount / 2).toLong().coerceAtLeast(1))

        return (1..safeCount).map { index ->
            val rawDue = when (mode) {
                SubmissionMode.WEEKLY -> firstSessionDate.plusWeeks(index.toLong())
                SubmissionMode.MIDTERM_ENDSEM -> {
                    if (index <= splitIndex) effectiveMidterm else semesterEndDate
                }
            }
            val (clampedDue, wasClamped) = clampDueDate(rawDue, semesterEndDate)

            TaskEntity(
                semesterId = semesterId,
                subjectId = subjectId,
                title = "$cleanPrefix $index",
                type = taskType,
                dueDate = clampedDue.toEpochDay(),
                status = TaskStatus.PENDING,
                templateGroup = templateGroup,
                submissionMode = mode,
                orderIndex = index,
                isClampedToSemEnd = wasClamped,
            )
        }
    }

    /**
     * Shifts a task's due date by +1 week when work continues into the following lab/week,
     * clamping to [semesterEndDate] if needed.
     */
    fun shiftDueDateByOneWeek(
        task: TaskEntity,
        semesterEndDate: LocalDate?,
        today: LocalDate = LocalDate.now(),
    ): TaskEntity {
        val baseDate = task.dueDate?.let { LocalDate.ofEpochDay(it) } ?: today
        val candidate = if (baseDate.isBefore(today)) today.plusWeeks(1) else baseDate.plusWeeks(1)
        val (clampedDue, wasClamped) = clampDueDate(candidate, semesterEndDate)
        return task.copy(
            dueDate = clampedDue.toEpochDay(),
            isClampedToSemEnd = wasClamped || task.isClampedToSemEnd,
        )
    }

    /**
     * Computes per-subject / per-templateGroup progress (e.g. "7/10 submitted").
     */
    fun computeProgress(tasks: List<TaskEntity>): List<TermworkProgress> =
        tasks
            .filter { !it.templateGroup.isNullOrBlank() }
            .groupBy { it.subjectId to it.templateGroup!! }
            .map { (key, groupTasks) ->
                TermworkProgress(
                    subjectId = key.first,
                    groupName = key.second,
                    doneCount = groupTasks.count { it.status == TaskStatus.DONE },
                    totalCount = groupTasks.size,
                )
            }
            .sortedBy { it.groupName }
}
