package com.dip.attendify.ui.tasks

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.SwipeToDismissBoxValue.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dip.attendify.data.entity.*
import com.dip.attendify.domain.TaskUrgency
import com.dip.attendify.ui.common.GlassCard
import com.dip.attendify.ui.common.NoTasksIllustration
import com.dip.attendify.ui.theme.AtRiskRed
import com.dip.attendify.ui.theme.AtRiskRedContainer
import com.dip.attendify.ui.theme.AttendanceGreen
import com.dip.attendify.ui.theme.OnAtRiskRedContainer
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dateFmt = DateTimeFormatter.ofPattern("dd MMM")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    onSubjectClick: (Int) -> Unit,
    vm: TasksViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tasks") },
                actions = {
                    if (state.filter != TaskFilter()) {
                        IconButton(onClick = vm::clearFilters) {
                            Icon(Icons.Default.FilterAltOff, "Clear filters")
                        }
                    }
                    IconButton(onClick = vm::openTemplateSheet) {
                        Icon(Icons.Default.PlaylistAdd, "Generate Termwork Series")
                    }
                    IconButton(onClick = vm::toggleShowDone) {
                        Icon(
                            if (state.filter.showDone) Icons.Default.VisibilityOff
                            else Icons.Default.Visibility,
                            contentDescription = "Toggle done",
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (state.subjects.isNotEmpty()) {
                FloatingActionButton(onClick = vm::openAddTaskSheet) {
                    Icon(Icons.Default.Add, "Add task")
                }
            }
        }
    ) { padding ->

        if (state.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            // ── Summary chips ──────────────────────────────────────────────
            if (state.pendingCount > 0 || state.overdueCount > 0 || state.dueTodayCount > 0 || state.imminentCount > 0) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier              = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    if (state.overdueCount > 0) {
                        SummaryChip(
                            label = "${state.overdueCount} overdue",
                            color = AtRiskRed,
                        )
                    }
                    if (state.dueTodayCount > 0) {
                        SummaryChip(
                            label = "${state.dueTodayCount} due today",
                            color = Color(0xFFFFA726),
                        )
                    }
                    if (state.imminentCount > 0) {
                        SummaryChip(
                            label = "${state.imminentCount} submission imminent",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (state.pendingCount > 0) {
                        SummaryChip(
                            label = "${state.pendingCount} pending",
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }

            // ── Termwork progress bars ─────────────────────────────────────
            if (state.termworkProgress.isNotEmpty()) {
                TermworkProgressRow(
                    items     = state.termworkProgress,
                    onClick   = { subId -> vm.setSubjectFilter(subId) },
                )
            }

            // ── Filter row ─────────────────────────────────────────────────
            FilterRow(state = state, vm = vm)

            // ── Task list ──────────────────────────────────────────────────
            if (state.filteredTasks.isEmpty()) {
                EmptyTasksState(
                    hasFilters = state.filter != TaskFilter(),
                    modifier   = Modifier.fillMaxSize(),
                )
            } else {
                LazyColumn(
                    contentPadding      = PaddingValues(
                        start  = 16.dp,
                        end    = 16.dp,
                        top    = 8.dp,
                        bottom = 88.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        state.filteredTasks,
                        key = { "${it.task.id}_${it.task.status.name}_${it.task.dueDate}" },
                    ) { item ->
                        SwipeableTaskCard(
                            item           = item,
                            onSwipeDone    = { vm.markDone(item.task) },
                            onCycleStatus  = { vm.cycleStatus(item.task) },
                            onShiftWeek    = { vm.shiftByOneWeek(item.task) },
                            onDelete       = { vm.deleteTask(item.task) },
                            onSubjectClick = { onSubjectClick(item.task.subjectId) },
                        )
                    }
                }
            }
        }
    }

    if (state.showAddTaskSheet && state.subjects.isNotEmpty()) {
        AddSingleTaskSheet(
            subjects  = state.subjects,
            onSave    = vm::addSingleTask,
            onDismiss = vm::closeAddTaskSheet,
        )
    }

    if (state.showTemplateSheet && state.subjects.isNotEmpty()) {
        TermworkTemplateSheet(
            subjects         = state.subjects,
            semesterStart    = state.semesterStartDate ?: LocalDate.now(),
            semesterEnd      = state.semesterEndDate ?: LocalDate.now().plusMonths(3),
            onGenerate       = vm::generateTermworkSeries,
            onDismiss        = vm::closeTemplateSheet,
        )
    }
}

// ── Filter row ────────────────────────────────────────────────────────────────

@Composable
private fun FilterRow(state: TasksScreenState, vm: TasksViewModel) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier              = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        // Subject filter
        state.subjects.forEach { subject ->
            val selected = state.filter.subjectId == subject.id
            FilterChip(
                selected = selected,
                onClick  = { vm.setSubjectFilter(if (selected) null else subject.id) },
                label    = { Text(subject.shortName) },
                leadingIcon = if (selected) {{
                    Icon(Icons.Default.Check, null, modifier = Modifier.size(14.dp))
                }} else null,
            )
        }

        // Type filter
        TaskType.entries.forEach { type ->
            val selected = state.filter.type == type
            FilterChip(
                selected = selected,
                onClick  = { vm.setTypeFilter(if (selected) null else type) },
                label    = {
                    Text(type.name.replace("_", " ").lowercase()
                        .replaceFirstChar { it.uppercase() })
                },
            )
        }

        // Auto-urgency filter
        listOf(
            TaskUrgency.OVERDUE,
            TaskUrgency.DUE_TODAY,
            TaskUrgency.SUBMISSION_IMMINENT,
            TaskUrgency.DUE_SOON,
        ).forEach { urgency ->
            val selected = state.filter.urgency == urgency
            FilterChip(
                selected = selected,
                onClick  = { vm.setUrgencyFilter(if (selected) null else urgency) },
                label    = { Text(urgency.label) },
            )
        }
    }
}

// ── Swipeable task card ───────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableTaskCard(
    item:           TaskItem,
    onSwipeDone:    () -> Unit,
    onCycleStatus:  () -> Unit,
    onShiftWeek:    () -> Unit,
    onDelete:       () -> Unit,
    onSubjectClick: () -> Unit,
) {
    val isDone = item.task.status == TaskStatus.DONE

    // Only swipeable if not already done
    if (!isDone) {
        val dismissState = rememberSwipeToDismissBoxState(
            confirmValueChange = { value ->
                if (value == EndToStart) { onSwipeDone(); true } else false
            }
        )
        SwipeToDismissBox(
            state             = dismissState,
            backgroundContent = {
                Box(
                    modifier         = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF4CAF50)),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier          = Modifier.padding(end = 20.dp),
                    ) {
                        Icon(Icons.Default.CheckCircle, null,
                            tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Mark done", color = Color.White,
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
            },
            enableDismissFromEndToStart = true,
            enableDismissFromStartToEnd = false,
        ) {
            TaskCard(
                item           = item,
                onCycleStatus  = onCycleStatus,
                onShiftWeek    = onShiftWeek,
                onDelete       = onDelete,
                onSubjectClick = onSubjectClick,
            )
        }
    } else {
        TaskCard(
            item           = item,
            onCycleStatus  = onCycleStatus,
            onShiftWeek    = onShiftWeek,
            onDelete       = onDelete,
            onSubjectClick = onSubjectClick,
        )
    }
}

// ── Task card ─────────────────────────────────────────────────────────────────

@Composable
private fun TaskCard(
    item:           TaskItem,
    onCycleStatus:  () -> Unit,
    onShiftWeek:    () -> Unit,
    onDelete:       () -> Unit,
    onSubjectClick: () -> Unit,
) {
    val task     = item.task
    val isDone   = task.status == TaskStatus.DONE
    val isOverdue = item.urgency == TaskUrgency.OVERDUE

    val subjectColor = runCatching {
        Color(android.graphics.Color.parseColor(item.subjectColor))
    }.getOrDefault(MaterialTheme.colorScheme.primary)

    val urgencyColor = when (item.urgency) {
        TaskUrgency.OVERDUE             -> AtRiskRed
        TaskUrgency.DUE_TODAY           -> Color(0xFFFFA726)
        TaskUrgency.SUBMISSION_IMMINENT -> MaterialTheme.colorScheme.error
        TaskUrgency.DUE_SOON            -> Color(0xFFFFCA28)
        TaskUrgency.UPCOMING            -> MaterialTheme.colorScheme.primary
        TaskUrgency.NO_DUE_DATE         -> MaterialTheme.colorScheme.outline
        TaskUrgency.DONE                -> AttendanceGreen
    }

    val statusColor by animateColorAsState(
        targetValue   = when (task.status) {
            TaskStatus.PENDING     -> MaterialTheme.colorScheme.surfaceContainerLow
            TaskStatus.IN_PROGRESS -> Color(0xFFFFA726).copy(alpha = 0.10f)
            TaskStatus.DONE        -> Color(0xFF4CAF50).copy(alpha = 0.08f)
        },
        animationSpec = tween(300),
        label         = "task_status_color",
    )

    var showDelete by remember { mutableStateOf(false) }

    GlassCard(
        shape     = RoundedCornerShape(12.dp),
        baseColor = statusColor,
        modifier  = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier          = Modifier.padding(12.dp),
        ) {
            // Status cycle button
            IconButton(
                onClick  = onCycleStatus,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = when (task.status) {
                        TaskStatus.PENDING     -> Icons.Outlined.RadioButtonUnchecked
                        TaskStatus.IN_PROGRESS -> Icons.Outlined.Pending
                        TaskStatus.DONE        -> Icons.Filled.CheckCircle
                    },
                    contentDescription = "Status",
                    tint               = when (task.status) {
                        TaskStatus.PENDING     -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        TaskStatus.IN_PROGRESS -> Color(0xFFFFA726)
                        TaskStatus.DONE        -> Color(0xFF4CAF50)
                    },
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    task.title,
                    style           = MaterialTheme.typography.bodyMedium,
                    fontWeight      = FontWeight.Medium,
                    maxLines        = 1,
                    overflow        = TextOverflow.Ellipsis,
                    textDecoration  = if (isDone) TextDecoration.LineThrough else null,
                    color           = if (isDone) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                )

                Spacer(Modifier.height(4.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                ) {
                    // Subject chip
                    Surface(
                        shape   = RoundedCornerShape(4.dp),
                        color   = subjectColor.copy(alpha = 0.12f),
                        onClick = onSubjectClick,
                    ) {
                        Text(
                            item.subjectName,
                            style    = MaterialTheme.typography.labelSmall,
                            color    = subjectColor,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }

                    // Type chip
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            task.type.name.replace("_", " ").lowercase()
                                .replaceFirstChar { it.uppercase() },
                            style    = MaterialTheme.typography.labelSmall,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }

                    // Due date + urgency badge
                    task.dueDate?.let { epochDay ->
                        Text(
                            LocalDate.ofEpochDay(epochDay).format(dateFmt),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOverdue || item.urgency == TaskUrgency.DUE_TODAY) urgencyColor
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (!isDone && (item.urgency == TaskUrgency.OVERDUE ||
                                item.urgency == TaskUrgency.DUE_TODAY ||
                                item.urgency == TaskUrgency.SUBMISSION_IMMINENT)) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = urgencyColor.copy(alpha = 0.15f),
                        ) {
                            Text(
                                item.urgency.label,
                                style    = MaterialTheme.typography.labelSmall,
                                color    = urgencyColor,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }

            // +1w spillover button for non-done tasks
            if (!isDone && task.dueDate != null) {
                TextButton(
                    onClick        = onShiftWeek,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier       = Modifier.height(28.dp),
                ) {
                    Text("+1w", style = MaterialTheme.typography.labelSmall)
                }
            }

            // Urgency dot
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(urgencyColor)
            )

            Spacer(Modifier.width(8.dp))

            IconButton(
                onClick  = { showDelete = true },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    Icons.Default.DeleteOutline, "Delete",
                    tint     = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title   = { Text("Delete task?") },
            text    = { Text("\"${task.title}\" will be permanently removed.") },
            confirmButton = {
                TextButton(onClick = { onDelete(); showDelete = false }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text("Cancel") }
            }
        )
    }
}

// ── Summary chip ──────────────────────────────────────────────────────────────

@Composable
private fun SummaryChip(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = color.copy(alpha = 0.18f),
    ) {
        Text(
            label,
            style    = MaterialTheme.typography.labelSmall,
            color    = color,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

// ── Empty state ───────────────────────────────────────────────────────────────

@Composable
private fun EmptyTasksState(hasFilters: Boolean, modifier: Modifier) {
    Column(
        modifier            = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NoTasksIllustration()
        Spacer(Modifier.height(16.dp))
        Text(
            if (hasFilters) "No tasks match your filters"
            else "No tasks yet",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            if (hasFilters) "Try clearing some filters"
            else "Tap + to add a task or use the Termwork Template generator",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ── Termwork progress row ─────────────────────────────────────────────────────

@Composable
private fun TermworkProgressRow(
    items:   List<SubjectTermworkProgress>,
    onClick: (Int) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier              = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        items.forEach { entry ->
            val subColor = runCatching {
                Color(android.graphics.Color.parseColor(entry.subject.colorHex))
            }.getOrDefault(MaterialTheme.colorScheme.primary)
            val pct = (entry.progress.fraction * 100).toInt()

            GlassCard(
                shape    = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .width(190.dp)
                    .clickable { onClick(entry.subject.id) },
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier              = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "${entry.subject.shortName} • ${entry.progress.groupName}",
                            style      = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines   = 1,
                            overflow   = TextOverflow.Ellipsis,
                            modifier   = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "${entry.progress.doneCount}/${entry.progress.totalCount}",
                            style      = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color      = subColor,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress   = { entry.progress.fraction },
                        color      = subColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier   = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${entry.progress.doneCount}/${entry.progress.totalCount} submitted ($pct%)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ── Add single task sheet ─────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSingleTaskSheet(
    subjects:  List<SubjectEntity>,
    onSave:    (Int, String, TaskType, LocalDate?, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedSubjectId by remember { mutableIntStateOf(subjects.first().id) }
    var title             by remember { mutableStateOf("") }
    var type              by remember { mutableStateOf(TaskType.ASSIGNMENT) }
    var dueDate           by remember { mutableStateOf<LocalDate?>(LocalDate.now().plusDays(7)) }
    var note              by remember { mutableStateOf("") }
    var showDatePicker    by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier            = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "New Task",
                style      = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )

            // Subject selector
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier              = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                subjects.forEach { sub ->
                    FilterChip(
                        selected = selectedSubjectId == sub.id,
                        onClick  = { selectedSubjectId = sub.id },
                        label    = { Text(sub.shortName) },
                    )
                }
            }

            OutlinedTextField(
                value         = title,
                onValueChange = { title = it },
                label         = { Text("Title (e.g. Lab 3 / Assignment 2)") },
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth(),
            )

            // Type selector
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier              = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                TaskType.entries.forEach { t ->
                    FilterChip(
                        selected = type == t,
                        onClick  = { type = t },
                        label    = {
                            Text(t.name.replace("_", " ").lowercase()
                                .replaceFirstChar { it.uppercase() })
                        },
                    )
                }
            }

            // Due date row
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = { showDatePicker = true }) {
                    Icon(Icons.Outlined.Event, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(dueDate?.format(dateFmt) ?: "No due date")
                }
                if (dueDate != null) {
                    TextButton(onClick = { dueDate = null }) {
                        Text("Clear")
                    }
                }
            }

            OutlinedTextField(
                value         = note,
                onValueChange = { note = it },
                label         = { Text("Note (optional)") },
                maxLines      = 2,
                modifier      = Modifier.fillMaxWidth(),
            )

            Button(
                onClick  = { onSave(selectedSubjectId, title, type, dueDate, note) },
                enabled  = title.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Add Task")
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (dueDate ?: LocalDate.now()).toEpochDay() * 86_400_000L
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton    = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { ms ->
                        dueDate = LocalDate.ofEpochDay(ms / 86_400_000L)
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton    = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

// ── Termwork Template Generator sheet ─────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TermworkTemplateSheet(
    subjects:      List<SubjectEntity>,
    semesterStart: LocalDate,
    semesterEnd:   LocalDate,
    onGenerate:    (Int, String, Int, TaskType, SubmissionMode, LocalDate, LocalDate?) -> Unit,
    onDismiss:     () -> Unit,
) {
    val defaultSub = subjects.firstOrNull { it.type != SubjectType.LECTURE } ?: subjects.first()
    var selectedSubjectId by remember { mutableIntStateOf(defaultSub.id) }
    var prefix            by remember { mutableStateOf("Experiment") }
    var countText         by remember { mutableStateOf("10") }
    var taskType          by remember { mutableStateOf(TaskType.LAB_REPORT) }
    var mode              by remember { mutableStateOf(SubmissionMode.WEEKLY) }
    var firstSessionDate  by remember { mutableStateOf(maxOf(semesterStart, LocalDate.now())) }
    var midtermDate       by remember {
        mutableStateOf(
            LocalDate.ofEpochDay((semesterStart.toEpochDay() + semesterEnd.toEpochDay()) / 2)
        )
    }
    var pickingFirst      by remember { mutableStateOf(false) }
    var pickingMidterm    by remember { mutableStateOf(false) }

    val count = countText.toIntOrNull()?.coerceIn(1, 30) ?: 0
    val willClamp = mode == SubmissionMode.WEEKLY &&
            count > 0 &&
            firstSessionDate.plusWeeks(count.toLong()).isAfter(semesterEnd)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier            = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Generate Termwork Series",
                style      = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Create numbered experiments or journals in one tap.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Subject selector
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier              = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                subjects.forEach { sub ->
                    FilterChip(
                        selected = selectedSubjectId == sub.id,
                        onClick  = { selectedSubjectId = sub.id },
                        label    = { Text(sub.shortName) },
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value         = prefix,
                    onValueChange = { prefix = it },
                    label         = { Text("Prefix") },
                    singleLine    = true,
                    modifier      = Modifier.weight(2f),
                )
                OutlinedTextField(
                    value         = countText,
                    onValueChange = { v -> countText = v.filter { it.isDigit() }.take(2) },
                    label         = { Text("Count") },
                    singleLine    = true,
                    modifier      = Modifier.weight(1f),
                )
            }

            // Submission mode
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == SubmissionMode.WEEKLY,
                    onClick  = { mode = SubmissionMode.WEEKLY },
                    label    = { Text("Weekly") },
                )
                FilterChip(
                    selected = mode == SubmissionMode.MIDTERM_ENDSEM,
                    onClick  = { mode = SubmissionMode.MIDTERM_ENDSEM },
                    label    = { Text("Midterm & Endsem") },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode == SubmissionMode.WEEKLY) {
                    OutlinedButton(onClick = { pickingFirst = true }) {
                        Text("Week 1: ${firstSessionDate.format(dateFmt)}")
                    }
                } else {
                    OutlinedButton(onClick = { pickingMidterm = true }) {
                        Text("Midterm: ${midtermDate.format(dateFmt)}")
                    }
                }
            }

            if (willClamp) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AtRiskRedContainer,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier          = Modifier.padding(10.dp),
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint               = OnAtRiskRedContainer,
                            modifier           = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Some tasks would pass sem end (${semesterEnd.format(dateFmt)}) and will be clamped with a Submission Imminent alert.",
                            style = MaterialTheme.typography.labelSmall,
                            color = OnAtRiskRedContainer,
                        )
                    }
                }
            }

            Button(
                onClick  = {
                    onGenerate(
                        selectedSubjectId,
                        prefix,
                        count,
                        taskType,
                        mode,
                        firstSessionDate,
                        if (mode == SubmissionMode.MIDTERM_ENDSEM) midtermDate else null,
                    )
                },
                enabled  = prefix.isNotBlank() && count in 1..30,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Generate ${prefix.trim()} 1..$count")
            }
        }
    }

    if (pickingFirst || pickingMidterm) {
        val initial = if (pickingFirst) firstSessionDate else midtermDate
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initial.toEpochDay() * 86_400_000L
        )
        DatePickerDialog(
            onDismissRequest = { pickingFirst = false; pickingMidterm = false },
            confirmButton    = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { ms ->
                        val picked = LocalDate.ofEpochDay(ms / 86_400_000L)
                        if (pickingFirst) firstSessionDate = picked else midtermDate = picked
                    }
                    pickingFirst = false
                    pickingMidterm = false
                }) { Text("OK") }
            },
            dismissButton    = {
                TextButton(onClick = { pickingFirst = false; pickingMidterm = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}