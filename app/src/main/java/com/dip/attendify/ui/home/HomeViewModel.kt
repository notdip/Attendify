package com.dip.attendify.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dip.attendify.core.SemesterManager
import com.dip.attendify.data.backup.SemesterBackupManager
import com.dip.attendify.data.db.dao.SubjectStatRaw
import com.dip.attendify.data.entity.SemesterEntity
import com.dip.attendify.data.entity.SubjectType
import com.dip.attendify.data.entity.SubjectEntity
import com.dip.attendify.data.entity.TaskEntity
import com.dip.attendify.data.entity.TimetableEntryEntity
import com.dip.attendify.data.entity.TimeSlotEntity
import com.dip.attendify.data.repository.AttendanceRepository
import com.dip.attendify.data.repository.SubjectRepository
import com.dip.attendify.data.repository.TaskRepository
import com.dip.attendify.data.repository.TimetableRepository
import com.dip.attendify.domain.AttendanceCalculator
import com.dip.attendify.domain.StreakCalculator
import com.dip.attendify.notifications.NotificationPrefs
import com.dip.attendify.notifications.NotificationSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

// ─────────────────────────────────────────────
// Subject summary shown on a home card
// ─────────────────────────────────────────────

data class SubjectSummary(
    val subject:    SubjectEntity,
    val present:    Int,
    val absent:     Int,
    val percentage: Float,
    val isAtRisk:   Boolean,
    val canSkip:    Int,
    val mustAttend: Int,
    val lecStats:   com.dip.attendify.domain.AttendanceCalculator.SplitStats? = null,
    val labStats:   com.dip.attendify.domain.AttendanceCalculator.SplitStats? = null,
)

// ─────────────────────────────────────────────
// Screen state
// ─────────────────────────────────────────────

data class HomeScreenState(
    val isLoading:          Boolean              = true,
    val semester:           SemesterEntity?      = null,
    val overallPercent:     Float                = 0f,
    val totalPresent:       Int                  = 0,
    val totalAbsent:        Int                  = 0,
    val totalCancelled:     Int                  = 0,
    val totalFilterLabel:   String?              = null,
    val showCustomizeTotal:  Boolean              = false,
    val showNotifSettings:   Boolean              = false,
    val notifSettings:       NotificationSettings = NotificationSettings(),
    val isSemesterEnded:     Boolean              = false,
    val showSemEndPrompt:   Boolean              = false,
    val backupMessage:      String?              = null,
    val subjectSummaries:   List<SubjectSummary> = emptyList(),
    val todaySessions:      List<TodaySession>   = emptyList(),
    val pendingTaskCount:   Int                  = 0,
    val streak:             Int                  = 0,
)

data class TodaySession(
    val subjectName:  String,
    val colorHex:     String,
    val startTime:    String,
    val endTime:      String,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val semesterManager:  SemesterManager,
    private val attendanceRepo:   AttendanceRepository,
    private val subjectRepo:      SubjectRepository,
    private val timetableRepo:    TimetableRepository,
    private val taskRepo:         TaskRepository,
    private val backupManager:    SemesterBackupManager,
    private val notifPrefs:       NotificationPrefs,
) : ViewModel() {

    private val dismissedSemEndIds = mutableSetOf<Int>()

    private val _state = MutableStateFlow(HomeScreenState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            notifPrefs.settings.collect { ns ->
                _state.update { it.copy(notifSettings = ns) }
            }
        }
        viewModelScope.launch {
            semesterManager.activeSemester
                .flatMapLatest { semester ->
                    if (semester == null) {
                        flowOf(HomeScreenState(isLoading = false, semester = null))
                    } else {
                        buildHomeFlow(semester)
                    }
                }
                .collect { state -> _state.value = state }
        }
    }

    private fun buildHomeFlow(semester: SemesterEntity): Flow<HomeScreenState> {
        val statsFlow     = attendanceRepo.observeSubjectStats(semester.id)
        val subjectsFlow  = subjectRepo.observeAll()
        val pendingFlow   = taskRepo.observePending(semester.id)
        val timetableFlow = timetableRepo.observeFullTimetable(semester.id)

        val allAttendanceFlow = attendanceRepo.observeHeatmapStats(semester.id)

        return combine(statsFlow, subjectsFlow, pendingFlow, timetableFlow) { stats, subjects, pending, _ ->
            // Key stats by subjectId — subjects with no attendance yet won't appear here
            val statsMap = stats.associateBy { it.subjectId }

            // Drive summaries from the full subject list so subjects show even with 0 attendance
            val allRecords = attendanceRepo.getAllForSemester(semester.id)
            val subjectHistoryMap = if (subjects.any { it.type == SubjectType.BOTH }) {
                allRecords.groupBy { it.subjectId }
            } else emptyMap()

            val summaries = subjects.map { subject ->
                val s = statsMap[subject.id]
                val present   = s?.present   ?: 0
                val absent    = s?.absent    ?: 0
                val cancelled = s?.cancelled ?: 0
                val total     = present + absent
                val pct       = if (total == 0) 0f else present.toFloat() / total * 100f
                val target    = semester.targetAttendancePercent.toFloat()
                val warning   = target - semester.warningBufferPercent
                val canSkip   = if (total == 0) 0 else
                    kotlin.math.max(0, (present * 100f / target - total).toInt())
                val mustAttend = if (pct >= target || total == 0) 0 else {
                    val num = target * total - 100f * present
                    val den = 100f - target
                    if (den <= 0f) Int.MAX_VALUE else kotlin.math.ceil(num / den).toInt()
                }
                val (lecStats, labStats) = if (subject.type == SubjectType.BOTH) {
                    AttendanceCalculator.computeSplit(
                        records       = subjectHistoryMap[subject.id] ?: emptyList(),
                        subjectType   = subject.type,
                        targetPercent = semester.targetAttendancePercent,
                        warningBuffer = semester.warningBufferPercent,
                    )
                } else Pair(null, null)

                SubjectSummary(
                    subject    = subject,
                    present    = present,
                    absent     = absent,
                    percentage = pct,
                    isAtRisk   = total > 0 && pct < warning,
                    canSkip    = canSkip,
                    mustAttend = mustAttend,
                    lecStats   = lecStats,
                    labStats   = labStats,
                )
            }.sortedBy { it.subject.name }

            // Overall stats computed using per-subject lecture/lab inclusion rules
            val calc = AttendanceCalculator.computeCustomTotal(allRecords, subjects, semester)
            val totalFilterLabel = buildTotalFilterLabel(subjects)

            val todaySessions = buildTodaySessions(semester)
            val ended = LocalDate.now().isAfter(LocalDate.ofEpochDay(semester.endDate))

            HomeScreenState(
                isLoading          = false,
                semester           = semester,
                overallPercent     = calc.overallPercent,
                totalPresent       = calc.totalPresent,
                totalAbsent        = calc.totalAbsent,
                totalCancelled     = calc.totalCancelled,
                totalFilterLabel   = totalFilterLabel,
                showCustomizeTotal = _state.value.showCustomizeTotal,
                showNotifSettings  = _state.value.showNotifSettings,
                notifSettings      = _state.value.notifSettings,
                isSemesterEnded    = ended,
                showSemEndPrompt   = ended && semester.id !in dismissedSemEndIds,
                backupMessage      = _state.value.backupMessage,
                subjectSummaries   = summaries,
                todaySessions      = todaySessions,
                pendingTaskCount   = pending.size,
                streak             = StreakCalculator.compute(allRecords).currentStreak,
            )
        }
    }

    private suspend fun buildTodaySessions(semester: SemesterEntity): List<TodaySession> {
        val today     = LocalDate.now()
        val dayOfWeek = today.dayOfWeek.value
        val entries   = timetableRepo.getEntriesForDay(semester.id, dayOfWeek)
        val subjects  = subjectRepo.getAll().associateBy { it.id }
        val slots     = timetableRepo.getAllSlots().associateBy { it.id }

        return entries.mapNotNull { entry ->
            val subject   = subjects[entry.subjectId]   ?: return@mapNotNull null
            val startSlot = slots[entry.startSlotId]    ?: return@mapNotNull null
            val endSlot   = slots[entry.endSlotId]      ?: return@mapNotNull null
            TodaySession(
                subjectName = subject.name,
                colorHex    = subject.colorHex,
                startTime   = startSlot.startTime,
                endTime     = endSlot.endTime,
            )
        }
    }

    private fun buildTotalFilterLabel(subjects: List<SubjectEntity>): String? {
        if (subjects.isEmpty()) return null
        val allIncluded = subjects.all { it.includeLecInTotal && it.includeLabInTotal }
        if (allIncluded) return null

        val lecturesOnly = subjects.all { it.includeLecInTotal && !it.includeLabInTotal }
        if (lecturesOnly) return "Lectures only"

        val includedCount = subjects.count { sub ->
            when (sub.type) {
                SubjectType.LECTURE -> sub.includeLecInTotal
                SubjectType.LAB     -> sub.includeLabInTotal
                SubjectType.BOTH    -> sub.includeLecInTotal || sub.includeLabInTotal
            }
        }
        return "Custom ($includedCount/${subjects.size} subjects)"
    }

    fun openCustomizeTotal()  = _state.update { it.copy(showCustomizeTotal = true) }
    fun closeCustomizeTotal() = _state.update { it.copy(showCustomizeTotal = false) }

    fun applyAllClassesPreset() {
        viewModelScope.launch {
            subjectRepo.getAll().forEach { sub ->
                if (!sub.includeLecInTotal || !sub.includeLabInTotal) {
                    subjectRepo.update(sub.copy(includeLecInTotal = true, includeLabInTotal = true))
                }
            }
        }
    }

    fun applyLecturesOnlyPreset() {
        viewModelScope.launch {
            subjectRepo.getAll().forEach { sub ->
                if (!sub.includeLecInTotal || sub.includeLabInTotal) {
                    subjectRepo.update(sub.copy(includeLecInTotal = true, includeLabInTotal = false))
                }
            }
        }
    }

    fun updateSubjectTotalInclusion(
        subject:    SubjectEntity,
        includeLec: Boolean,
        includeLab: Boolean,
    ) {
        viewModelScope.launch {
            subjectRepo.update(
                subject.copy(
                    includeLecInTotal = includeLec,
                    includeLabInTotal = includeLab,
                )
            )
        }
    }

    fun dismissSemEndPrompt() {
        _state.value.semester?.let { dismissedSemEndIds.add(it.id) }
        _state.update { it.copy(showSemEndPrompt = false) }
    }

    fun clearBackupMessage() = _state.update { it.copy(backupMessage = null) }

    fun prepareJsonExport(onReady: (fileName: String, content: String) -> Unit) {
        val sem = _state.value.semester ?: return
        viewModelScope.launch {
            val content = backupManager.exportSemesterJson(sem)
            val safeName = sem.name.replace(Regex("[^A-Za-z0-9_-]"), "_")
            onReady("attendify_${safeName}.json", content)
        }
    }

    fun prepareCsvExport(onReady: (fileName: String, content: String) -> Unit) {
        val sem = _state.value.semester ?: return
        viewModelScope.launch {
            val content = backupManager.exportSemesterCsv(sem)
            val safeName = sem.name.replace(Regex("[^A-Za-z0-9_-]"), "_")
            onReady("attendify_${safeName}.csv", content)
        }
    }

    fun importJson(jsonText: String) {
        viewModelScope.launch {
            val res = backupManager.importSemesterJson(jsonText)
            _state.update {
                it.copy(
                    backupMessage = res.fold(
                        onSuccess = { name -> "Imported semester \"$name\"" },
                        onFailure = { err -> "JSON import failed: ${err.message}" },
                    ),
                    showSemEndPrompt = false,
                )
            }
        }
    }

    fun importTimetableCsv(csvText: String) {
        viewModelScope.launch {
            val res = backupManager.importTimetableCsv(csvText)
            _state.update {
                it.copy(
                    backupMessage = res.fold(
                        onSuccess = { count -> "Imported $count timetable entries from CSV" },
                        onFailure = { err -> "CSV import failed: ${err.message}" },
                    )
                )
            }
        }
    }

    fun openNotifSettings()  = _state.update { it.copy(showNotifSettings = true) }
    fun closeNotifSettings() = _state.update { it.copy(showNotifSettings = false) }

    fun setDailyMarkReminder(enabled: Boolean) {
        viewModelScope.launch { notifPrefs.setDailyMarkReminder(enabled) }
    }

    fun setTaskAlerts(enabled: Boolean) {
        viewModelScope.launch { notifPrefs.setTaskAlerts(enabled) }
    }

    fun setLowAttendanceAlerts(enabled: Boolean) {
        viewModelScope.launch { notifPrefs.setLowAttendanceAlerts(enabled) }
    }
}