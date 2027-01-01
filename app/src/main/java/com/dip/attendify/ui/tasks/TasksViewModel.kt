package com.dip.attendify.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dip.attendify.core.SemesterManager
import com.dip.attendify.data.entity.*
import com.dip.attendify.data.repository.SubjectRepository
import com.dip.attendify.data.repository.TaskRepository
import com.dip.attendify.domain.TaskScheduler
import com.dip.attendify.domain.TaskUrgency
import com.dip.attendify.domain.TermworkProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

// ─────────────────────────────────────────────
// Filter state
// ─────────────────────────────────────────────

data class TaskFilter(
    val subjectId: Int?          = null,   // null = all subjects
    val type:      TaskType?     = null,   // null = all types
    val urgency:   TaskUrgency?  = null,   // null = all urgencies
    val showDone:  Boolean       = false,
)

// ─────────────────────────────────────────────
// Task with resolved subject name + color + auto urgency
// ─────────────────────────────────────────────

data class TaskItem(
    val task:          TaskEntity,
    val subjectName:   String,
    val subjectColor:  String,
    val urgency:       TaskUrgency,
)

data class SubjectTermworkProgress(
    val subject:  SubjectEntity,
    val progress: TermworkProgress,
)

// ─────────────────────────────────────────────
// Screen state
// ─────────────────────────────────────────────

data class TasksScreenState(
    val isLoading:         Boolean                        = true,
    val semesterEndDate:   LocalDate?                     = null,
    val semesterStartDate: LocalDate?                     = null,
    val allTasks:          List<TaskItem>                 = emptyList(),
    val filteredTasks:     List<TaskItem>                 = emptyList(),
    val subjects:          List<SubjectEntity>            = emptyList(),
    val termworkProgress:  List<SubjectTermworkProgress>  = emptyList(),
    val filter:            TaskFilter                     = TaskFilter(),
    val pendingCount:      Int                            = 0,
    val overdueCount:      Int                            = 0,
    val dueTodayCount:     Int                            = 0,
    val imminentCount:     Int                            = 0,
    val showAddTaskSheet:  Boolean                        = false,
    val showTemplateSheet: Boolean                        = false,
)

@HiltViewModel
class TasksViewModel @Inject constructor(
    private val semesterManager: SemesterManager,
    private val taskRepo:        TaskRepository,
    private val subjectRepo:     SubjectRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(TasksScreenState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val semester = semesterManager.getActiveSemester()
            if (semester == null) {
                _state.update { it.copy(isLoading = false) }
                return@launch
            }

            val semStart = LocalDate.ofEpochDay(semester.startDate)
            val semEnd   = LocalDate.ofEpochDay(semester.endDate)

            combine(
                taskRepo.observeAllForSemester(semester.id),
                subjectRepo.observeAll(),
            ) { tasks, subjects ->
                val subjectMap = subjects.associateBy { it.id }
                val today      = LocalDate.now()

                val items = tasks.mapNotNull { task ->
                    val subject = subjectMap[task.subjectId] ?: return@mapNotNull null
                    val urgency = TaskScheduler.computeUrgency(task, today, semEnd)
                    TaskItem(
                        task         = task,
                        subjectName  = subject.name,
                        subjectColor = subject.colorHex,
                        urgency      = urgency,
                    )
                }

                val pending  = items.count { it.task.status != TaskStatus.DONE }
                val overdue  = items.count { it.urgency == TaskUrgency.OVERDUE }
                val dueToday = items.count { it.urgency == TaskUrgency.DUE_TODAY }
                val imminent = items.count { it.urgency == TaskUrgency.SUBMISSION_IMMINENT }

                val progressList = TaskScheduler.computeProgress(tasks).mapNotNull { prog ->
                    val sub = subjectMap[prog.subjectId] ?: return@mapNotNull null
                    SubjectTermworkProgress(sub, prog)
                }

                _state.update { st ->
                    val filtered = applyFilter(items, st.filter)
                    st.copy(
                        isLoading         = false,
                        semesterStartDate = semStart,
                        semesterEndDate   = semEnd,
                        allTasks          = items,
                        filteredTasks     = filtered,
                        subjects          = subjects,
                        termworkProgress  = progressList,
                        pendingCount      = pending,
                        overdueCount      = overdue,
                        dueTodayCount     = dueToday,
                        imminentCount     = imminent,
                    )
                }
            }.collect()
        }
    }

    // ── Filter ────────────────────────────────

    fun setSubjectFilter(id: Int?)        = updateFilter { it.copy(subjectId = id) }
    fun setTypeFilter(type: TaskType?)    = updateFilter { it.copy(type = type) }
    fun setUrgencyFilter(u: TaskUrgency?) = updateFilter { it.copy(urgency = u) }
    fun toggleShowDone()                  = updateFilter { it.copy(showDone = !it.showDone) }
    fun clearFilters()                    = updateFilter { TaskFilter() }

    private fun updateFilter(transform: (TaskFilter) -> TaskFilter) {
        _state.update { st ->
            val newFilter = transform(st.filter)
            st.copy(
                filter        = newFilter,
                filteredTasks = applyFilter(st.allTasks, newFilter),
            )
        }
    }

    private fun applyFilter(items: List<TaskItem>, filter: TaskFilter): List<TaskItem> {
        return items
            .filter { filter.subjectId == null || it.task.subjectId == filter.subjectId }
            .filter { filter.type      == null || it.task.type      == filter.type }
            .filter { filter.urgency   == null || it.urgency        == filter.urgency }
            .filter { filter.showDone || it.task.status != TaskStatus.DONE }
            .sortedWith(
                compareBy<TaskItem> { it.task.status == TaskStatus.DONE }
                    .thenBy { it.urgency.sortOrder }
                    .thenBy {
                        it.task.dueDate?.let { d -> LocalDate.ofEpochDay(d) }
                            ?: LocalDate.MAX
                    }
                    .thenBy { it.task.orderIndex }
            )
    }

    // ── Actions ───────────────────────────────

    fun markDone(task: TaskEntity) {
        viewModelScope.launch {
            taskRepo.updateStatus(task.id, TaskStatus.DONE)
        }
    }

    fun undoDone(task: TaskEntity) {
        viewModelScope.launch {
            taskRepo.updateStatus(task.id, TaskStatus.PENDING)
        }
    }

    fun cycleStatus(task: TaskEntity) {
        val next = when (task.status) {
            TaskStatus.PENDING     -> TaskStatus.IN_PROGRESS
            TaskStatus.IN_PROGRESS -> TaskStatus.DONE
            TaskStatus.DONE        -> TaskStatus.PENDING
        }
        viewModelScope.launch { taskRepo.updateStatus(task.id, next) }
    }

    fun deleteTask(task: TaskEntity) {
        viewModelScope.launch { taskRepo.deleteById(task.id) }
    }

    fun shiftByOneWeek(task: TaskEntity) {
        viewModelScope.launch {
            val semEnd = _state.value.semesterEndDate
            val updated = TaskScheduler.shiftDueDateByOneWeek(task, semEnd)
            taskRepo.update(updated)
        }
    }

    fun openAddTaskSheet()     = _state.update { it.copy(showAddTaskSheet = true) }
    fun closeAddTaskSheet()    = _state.update { it.copy(showAddTaskSheet = false) }
    fun openTemplateSheet()    = _state.update { it.copy(showTemplateSheet = true) }
    fun closeTemplateSheet()   = _state.update { it.copy(showTemplateSheet = false) }

    fun addSingleTask(
        subjectId: Int,
        title:     String,
        type:      TaskType,
        dueDate:   LocalDate?,
        note:      String,
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val sem = semesterManager.getActiveSemester() ?: return@launch
            val semEnd = LocalDate.ofEpochDay(sem.endDate)
            val clamped = dueDate?.let { TaskScheduler.clampDueDate(it, semEnd) }
            taskRepo.insert(
                TaskEntity(
                    semesterId        = sem.id,
                    subjectId         = subjectId,
                    title             = title.trim(),
                    type              = type,
                    dueDate           = clamped?.first?.toEpochDay(),
                    note              = note.trim().ifBlank { null },
                    isClampedToSemEnd = clamped?.second == true,
                )
            )
            _state.update { it.copy(showAddTaskSheet = false) }
        }
    }

    fun generateTermworkSeries(
        subjectId:        Int,
        prefix:           String,
        count:            Int,
        taskType:         TaskType,
        mode:             SubmissionMode,
        firstSessionDate: LocalDate,
        midtermDate:      LocalDate?,
    ) {
        viewModelScope.launch {
            val sem = semesterManager.getActiveSemester() ?: return@launch
            val semEnd = LocalDate.ofEpochDay(sem.endDate)
            val generated = TaskScheduler.generateTermworkSeries(
                semesterId       = sem.id,
                subjectId        = subjectId,
                prefix           = prefix,
                count            = count,
                taskType         = taskType,
                mode             = mode,
                firstSessionDate = firstSessionDate,
                midtermDate      = midtermDate,
                semesterEndDate  = semEnd,
            )
            taskRepo.insertAll(generated)
            _state.update { it.copy(showTemplateSheet = false) }
        }
    }
}