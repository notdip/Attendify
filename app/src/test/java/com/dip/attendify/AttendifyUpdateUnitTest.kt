package com.dip.attendify

import com.dip.attendify.data.entity.*
import com.dip.attendify.domain.AttendanceCalculator
import com.dip.attendify.domain.CsvTimetableParser
import com.dip.attendify.domain.TaskScheduler
import com.dip.attendify.domain.TaskUrgency
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AttendifyUpdateUnitTest {

    @Test
    fun customTotal_excludesLabsWhenConfigured() {
        val sem = SemesterEntity(
            id = 1,
            name = "Sem 5",
            startDate = LocalDate.of(2026, 7, 1).toEpochDay(),
            endDate = LocalDate.of(2026, 11, 15).toEpochDay(),
        )
        val os = SubjectEntity(
            id = 1,
            name = "Operating Systems",
            shortName = "OS",
            colorHex = "#FF5722",
            type = SubjectType.BOTH,
            includeLecInTotal = true,
            includeLabInTotal = false,
        )
        val extra = SubjectEntity(
            id = 2,
            name = "Audit Course",
            shortName = "AC",
            colorHex = "#2196F3",
            type = SubjectType.LECTURE,
            includeLecInTotal = false,
            includeLabInTotal = false,
        )
        val records = listOf(
            // OS Lecture: Present (included)
            AttendanceEntity(1, 1, 1, 100L, 1, 1, 1, SessionType.REGULAR, AttendanceStatus.PRESENT),
            // OS Lab (2 slots): Absent (excluded because includeLabInTotal = false)
            AttendanceEntity(2, 1, 1, 101L, 2, 2, 3, SessionType.REGULAR, AttendanceStatus.ABSENT),
            // Audit Course: Absent (excluded because includeLecInTotal = false)
            AttendanceEntity(3, 1, 2, 102L, 3, 1, 1, SessionType.REGULAR, AttendanceStatus.ABSENT),
        )

        val result = AttendanceCalculator.computeCustomTotal(records, listOf(os, extra), sem)
        assertEquals(1, result.totalPresent)
        assertEquals(0, result.totalAbsent)
        assertEquals(100f, result.overallPercent, 0.01f)
    }

    @Test
    fun taskScheduler_weeklySeriesClampsToSemEnd() {
        val start = LocalDate.of(2026, 10, 1)
        val semEnd = LocalDate.of(2026, 10, 20)

        val tasks = TaskScheduler.generateTermworkSeries(
            semesterId = 1,
            subjectId = 1,
            prefix = "Experiment",
            count = 5,
            mode = SubmissionMode.WEEKLY,
            firstSessionDate = start,
            semesterEndDate = semEnd,
        )

        assertEquals(5, tasks.size)
        // Week 1 -> Oct 8 (not clamped), Week 2 -> Oct 15 (not clamped), Week 3..5 -> clamped to Oct 20
        assertFalse(tasks[0].isClampedToSemEnd)
        assertFalse(tasks[1].isClampedToSemEnd)
        assertTrue(tasks[2].isClampedToSemEnd)
        assertEquals(semEnd.toEpochDay(), tasks[2].dueDate)
        assertEquals(semEnd.toEpochDay(), tasks[4].dueDate)
        assertEquals(TaskUrgency.SUBMISSION_IMMINENT, TaskScheduler.computeUrgency(tasks[2], LocalDate.of(2026, 10, 10), semEnd))
    }

    @Test
    fun taskScheduler_midtermEndsemSplitsEvenly() {
        val start = LocalDate.of(2026, 7, 1)
        val midterm = LocalDate.of(2026, 9, 1)
        val semEnd = LocalDate.of(2026, 11, 15)

        val tasks = TaskScheduler.generateTermworkSeries(
            semesterId = 1,
            subjectId = 1,
            prefix = "Journal",
            count = 10,
            mode = SubmissionMode.MIDTERM_ENDSEM,
            firstSessionDate = start,
            midtermDate = midterm,
            semesterEndDate = semEnd,
        )

        assertEquals(10, tasks.size)
        assertTrue(tasks.take(5).all { it.dueDate == midterm.toEpochDay() })
        assertTrue(tasks.drop(5).all { it.dueDate == semEnd.toEpochDay() })
    }

    @Test
    fun taskScheduler_autoUrgencyDetectsOverdueAndDueToday() {
        val today = LocalDate.of(2026, 10, 10)
        val semEnd = LocalDate.of(2026, 11, 30)

        val overdue = TaskEntity(1, 1, 1, "Exp 1", TaskType.LAB_REPORT, dueDate = today.minusDays(1).toEpochDay())
        val dueToday = TaskEntity(2, 1, 1, "Exp 2", TaskType.LAB_REPORT, dueDate = today.toEpochDay())
        val done = TaskEntity(3, 1, 1, "Exp 3", TaskType.LAB_REPORT, dueDate = today.minusDays(2).toEpochDay(), status = TaskStatus.DONE)

        assertEquals(TaskUrgency.OVERDUE, TaskScheduler.computeUrgency(overdue, today, semEnd))
        assertEquals(TaskUrgency.DUE_TODAY, TaskScheduler.computeUrgency(dueToday, today, semEnd))
        assertEquals(TaskUrgency.DONE, TaskScheduler.computeUrgency(done, today, semEnd))
    }

    @Test
    fun csvTimetableParser_parsesValidRowsAndSkipsHeader() {
        val csv = """
            Day,StartTime,EndTime,SubjectName,ShortName,Type
            Mon,09:00,10:00,Operating Systems,OS,LECTURE
            Tuesday,14:00,16:00,OS Lab,OSL,LAB
        """.trimIndent()

        val result = CsvTimetableParser.parse(csv)
        assertTrue(result.errors.isEmpty())
        assertEquals(2, result.rows.size)
        assertEquals(1, result.rows[0].dayOfWeek)
        assertEquals("OS", result.rows[0].shortName)
        assertEquals(SubjectType.LAB, result.rows[1].subjectType)
    }
}
