package com.dip.attendify.notifications

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.dip.attendify.core.SemesterManager
import com.dip.attendify.data.entity.AttendanceStatus
import com.dip.attendify.data.repository.AttendanceRepository
import com.dip.attendify.data.repository.SubjectRepository
import com.dip.attendify.data.repository.TaskRepository
import com.dip.attendify.data.repository.TimetableRepository
import com.dip.attendify.domain.AttendanceCalculator
import com.dip.attendify.domain.TaskScheduler
import com.dip.attendify.domain.TaskUrgency
import com.dip.attendify.widget.AttendifyWidget
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

@HiltWorker
class DailyDigestWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val semesterManager: SemesterManager,
    private val timetableRepo: TimetableRepository,
    private val attendanceRepo: AttendanceRepository,
    private val subjectRepo: SubjectRepository,
    private val taskRepo: TaskRepository,
    private val notifPrefs: NotificationPrefs,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        // Always refresh home screen widget alongside background digest
        runCatching { AttendifyWidget().updateAll(applicationContext) }

        val semester = semesterManager.getActiveSemester() ?: return Result.success()
        val settings = notifPrefs.getCurrent()
        val today = LocalDate.now()
        val semEnd = LocalDate.ofEpochDay(semester.endDate)

        // 1. Daily mark attendance reminder
        if (settings.dailyMarkReminder && !today.isAfter(semEnd)) {
            val ttEntries = timetableRepo.getEntriesForDay(semester.id, today.dayOfWeek.value)
            val savedToday = attendanceRepo.getForDate(semester.id, today.toEpochDay())
                .associateBy { Triple(it.subjectId, it.startSlotId, it.endSlotId) }
            val unmarked = ttEntries.count { entry ->
                val rec = savedToday[Triple(entry.subjectId, entry.startSlotId, entry.endSlotId)]
                rec == null
            }
            if (unmarked > 0) {
                AttendifyNotificationHelper.postMarkReminder(applicationContext, unmarked)
            }
        }

        // 2. Task due-today / overdue / submission imminent alerts
        if (settings.taskAlerts) {
            val pending = taskRepo.observePending(semester.id).first()
            val urgencies = pending.map { it to TaskScheduler.computeUrgency(it, today, semEnd) }
            val overdueCount = urgencies.count { it.second == TaskUrgency.OVERDUE }
            val dueTodayCount = urgencies.count { it.second == TaskUrgency.DUE_TODAY }
            val imminentCount = urgencies.count { it.second == TaskUrgency.SUBMISSION_IMMINENT }

            val parts = buildList {
                if (overdueCount > 0) add("$overdueCount overdue")
                if (dueTodayCount > 0) add("$dueTodayCount due today")
                if (imminentCount > 0) add("$imminentCount submission imminent")
            }
            if (parts.isNotEmpty()) {
                val title = if (imminentCount > 0) "Submission Imminent" else "Pending Tasks & Termwork"
                AttendifyNotificationHelper.postTaskAlert(
                    context = applicationContext,
                    title = title,
                    body = "You have ${parts.joinToString(", ")}.",
                )
            }
        }

        // 3. Low attendance / at-risk subject alerts
        if (settings.lowAttendanceAlerts) {
            val subjects = subjectRepo.getAll()
            val allRecords = attendanceRepo.getAllForSemester(semester.id)
            val calc = AttendanceCalculator.computeCustomTotal(allRecords, subjects, semester)
            val atRiskNames = calc.subjectStats
                .filter { it.isAtRisk && (it.present + it.absent) > 0 }
                .mapNotNull { stat -> subjects.find { it.id == stat.subjectId }?.shortName }
            if (atRiskNames.isNotEmpty()) {
                AttendifyNotificationHelper.postLowAttendanceAlert(
                    context = applicationContext,
                    body = "Below target in: ${atRiskNames.joinToString(", ")}. Check safe-to-skip counts.",
                )
            }
        }

        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "attendify_daily_digest"

        fun scheduleDaily(context: Context, hour: Int = 20, minute: Int = 0) {
            val now = LocalDateTime.now()
            var nextRun = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
            if (!nextRun.isAfter(now)) {
                nextRun = nextRun.plusDays(1)
            }
            val initialDelayMinutes = Duration.between(now, nextRun).toMinutes().coerceAtLeast(1)

            val request = PeriodicWorkRequestBuilder<DailyDigestWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<DailyDigestWorker>().build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
