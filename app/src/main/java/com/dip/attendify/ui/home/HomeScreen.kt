package com.dip.attendify.ui.home

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dip.attendify.data.entity.SubjectEntity
import com.dip.attendify.data.entity.SubjectType
import com.dip.attendify.notifications.AttendifyNotificationHelper
import com.dip.attendify.notifications.DailyDigestWorker
import com.dip.attendify.notifications.NotificationSettings
import com.dip.attendify.ui.common.GlassCard
import com.dip.attendify.ui.common.WelcomeIllustration
import com.dip.attendify.ui.theme.AtRiskRed
import com.dip.attendify.ui.theme.AtRiskRedContainer
import com.dip.attendify.ui.theme.OnAtRiskRedContainer
import com.dip.attendify.ui.theme.AttendanceGreen
import kotlin.math.min
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val semesterDateFmt = DateTimeFormatter.ofPattern("dd MMM")

@Composable
fun HomeScreen(
    onSubjectClick:   (Int) -> Unit,
    onManageSubjects: () -> Unit,
    onNewSemester:    () -> Unit,
    onEditSemester:   () -> Unit = {},
    onSummary:        () -> Unit = {},
    vm: HomeViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingExportContent by remember { mutableStateOf<String?>(null) }

    val createJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val content = pendingExportContent ?: return@rememberLauncherForActivityResult
        pendingExportContent = null
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(content) }
        }
    }

    val createCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        val content = pendingExportContent ?: return@rememberLauncherForActivityResult
        pendingExportContent = null
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(content) }
        }
    }

    val openJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (text != null) vm.importJson(text)
        }
    }

    val openCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (text != null) vm.importTimetableCsv(text)
        }
    }

    LaunchedEffect(state.backupMessage) {
        state.backupMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.clearBackupMessage()
        }
    }

    val onExportJsonClick = {
        vm.prepareJsonExport { fileName, content ->
            pendingExportContent = content
            createJsonLauncher.launch(fileName)
        }
    }

    val onExportCsvClick = {
        vm.prepareCsvExport { fileName, content ->
            pendingExportContent = content
            createCsvLauncher.launch(fileName)
        }
    }

    val onImportJsonClick = {
        openJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
    }

    val onImportCsvClick = {
        openCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
    }

    when {
        state.isLoading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        state.semester == null -> {
            WelcomeEmptyState(
                onCreateSemester = onNewSemester,
                onImportJson     = onImportJsonClick,
            )
        }

        else -> {
            HomeContent(
                state              = state,
                snackbarHostState  = snackbarHostState,
                onSubjectClick     = onSubjectClick,
                onManageSubjects   = onManageSubjects,
                onNewSemester      = onNewSemester,
                onEditSemester     = onEditSemester,
                onSummary          = onSummary,
                onCustomizeTotal   = vm::openCustomizeTotal,
                onExportJson       = onExportJsonClick,
                onExportCsv        = onExportCsvClick,
                onImportJson       = onImportJsonClick,
                onImportCsv        = onImportCsvClick,
                onNotifSettings    = vm::openNotifSettings,
            )

            if (state.showNotifSettings) {
                NotificationSettingsSheet(
                    settings               = state.notifSettings,
                    onToggleDailyMark      = vm::setDailyMarkReminder,
                    onToggleTaskAlerts     = vm::setTaskAlerts,
                    onToggleLowAttendance  = vm::setLowAttendanceAlerts,
                    onRunDigestNow         = { DailyDigestWorker.runNow(context) },
                    onDismiss              = vm::closeNotifSettings,
                )
            }

            if (state.showCustomizeTotal) {
                CustomizeTotalSheet(
                    subjects       = state.subjectSummaries.map { it.subject },
                    onAllClasses   = vm::applyAllClassesPreset,
                    onLecturesOnly = vm::applyLecturesOnlyPreset,
                    onToggle       = vm::updateSubjectTotalInclusion,
                    onDismiss      = vm::closeCustomizeTotal,
                )
            }

            if (state.showSemEndPrompt && state.semester != null) {
                SemesterEndedDialog(
                    semesterName   = state.semester!!.name,
                    onExportJson   = onExportJsonClick,
                    onExportCsv    = onExportCsvClick,
                    onNewSemester  = {
                        vm.dismissSemEndPrompt()
                        onNewSemester()
                    },
                    onImportJson   = onImportJsonClick,
                    onDismiss      = vm::dismissSemEndPrompt,
                )
            }
        }
    }
}

// ── Welcome / empty state ─────────────────────────────────────────────────────

@Composable
private fun WelcomeEmptyState(
    onCreateSemester: () -> Unit,
    onImportJson:     () -> Unit = {},
) {
    Column(
        modifier             = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement  = Arrangement.Center,
        horizontalAlignment  = Alignment.CenterHorizontally,
    ) {
        WelcomeIllustration()
        Spacer(Modifier.height(24.dp))
        Text(
            "Welcome to Attendify",
            style      = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Set up your semester to start tracking attendance, managing tasks, and staying on top of your academics.",
            style     = MaterialTheme.typography.bodyMedium,
            color     = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        Button(
            onClick  = onCreateSemester,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Create Semester")
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick  = onImportJson,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.FileOpen, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Import Backup (JSON)")
        }
    }
}

// ── Main content ──────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeContent(
    state:             HomeScreenState,
    snackbarHostState: SnackbarHostState,
    onSubjectClick:    (Int) -> Unit,
    onManageSubjects:  () -> Unit,
    onNewSemester:     () -> Unit,
    onEditSemester:    () -> Unit = {},
    onSummary:         () -> Unit = {},
    onCustomizeTotal:  () -> Unit = {},
    onExportJson:      () -> Unit = {},
    onExportCsv:       () -> Unit = {},
    onImportJson:      () -> Unit = {},
    onImportCsv:       () -> Unit = {},
    onNotifSettings:   () -> Unit = {},
) {
    var showMenu by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column(
                        modifier = Modifier.clickable(onClick = onEditSemester),
                    ) {
                        Text(state.semester?.name ?: "Home")
                        state.semester?.let { sem ->
                            Text(
                                text  = "${LocalDate.ofEpochDay(sem.startDate).format(semesterDateFmt)}" +
                                        "  –  " +
                                        LocalDate.ofEpochDay(sem.endDate).format(semesterDateFmt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onManageSubjects) {
                        Icon(Icons.Outlined.MenuBook, "Manage Subjects")
                    }
                    IconButton(onClick = onSummary) {
                        Icon(Icons.Outlined.Assessment, "Semester Summary")
                    }
                    IconButton(onClick = onNewSemester) {
                        Icon(Icons.Outlined.Add, "New Semester")
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, "More options")
                        }
                        DropdownMenu(
                            expanded         = showMenu,
                            onDismissRequest = { showMenu = false },
                        ) {
                            DropdownMenuItem(
                                text        = { Text("Export Semester (JSON)") },
                                leadingIcon = { Icon(Icons.Outlined.SaveAlt, null) },
                                onClick     = { showMenu = false; onExportJson() },
                            )
                            DropdownMenuItem(
                                text        = { Text("Export Semester (CSV)") },
                                leadingIcon = { Icon(Icons.Outlined.TableChart, null) },
                                onClick     = { showMenu = false; onExportCsv() },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text        = { Text("Import Semester (JSON)") },
                                leadingIcon = { Icon(Icons.Outlined.FileOpen, null) },
                                onClick     = { showMenu = false; onImportJson() },
                            )
                            DropdownMenuItem(
                                text        = { Text("Import Timetable (CSV)") },
                                leadingIcon = { Icon(Icons.Outlined.UploadFile, null) },
                                onClick     = { showMenu = false; onImportCsv() },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text        = { Text("Notification Settings") },
                                leadingIcon = { Icon(Icons.Outlined.Notifications, null) },
                                onClick     = { showMenu = false; onNotifSettings() },
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding      = PaddingValues(
                start  = 16.dp, end = 16.dp,
                top    = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {

            // ── Overall attendance ring + breakdown ────────────────────────
            item {
                OverallAttendanceCard(
                    percent          = state.overallPercent,
                    present          = state.totalPresent,
                    absent           = state.totalAbsent,
                    cancelled        = state.totalCancelled,
                    target           = state.semester?.targetAttendancePercent ?: 75,
                    totalFilterLabel = state.totalFilterLabel,
                    onCustomizeTotal = onCustomizeTotal,
                )
            }

            // ── Today's schedule preview ───────────────────────────────────
            if (state.todaySessions.isNotEmpty()) {
                item {
                    TodayScheduleCard(sessions = state.todaySessions)
                }
            }

            // ── Quick stats row ────────────────────────────────────────────
            item {
                QuickStatsRow(
                    pendingTasks = state.pendingTaskCount,
                    streak       = state.streak,
                )
            }

            // ── Subject cards header ───────────────────────────────────────
            item {
                Row(
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier              = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Subjects",
                        style      = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(onClick = onManageSubjects) {
                        Text("Manage")
                    }
                }
            }

            // ── Subject cards ──────────────────────────────────────────────
            if (state.subjectSummaries.isEmpty()) {
                item {
                    EmptySubjectsHint(onManageSubjects = onManageSubjects)
                }
            } else {
                items(state.subjectSummaries, key = { it.subject.id }) { summary ->
                    SubjectAttendanceCard(
                        summary  = summary,
                        target   = state.semester?.targetAttendancePercent ?: 75,
                        onClick  = { onSubjectClick(summary.subject.id) },
                    )
                }
            }
        }
    }
}

// ── Overall attendance card ───────────────────────────────────────────────────

@Composable
private fun OverallAttendanceCard(
    percent:          Float,
    present:          Int,
    absent:           Int,
    cancelled:        Int,
    target:           Int,
    totalFilterLabel: String? = null,
    onCustomizeTotal: () -> Unit = {},
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor   = MaterialTheme.colorScheme.surfaceVariant
    val isAtRisk     = percent < target

    val animatedPercent by animateFloatAsState(
        targetValue   = percent / 100f,
        animationSpec = tween(800, easing = EaseOutCubic),
        label         = "overall_ring",
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier            = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Ring
            Box(
                contentAlignment = Alignment.Center,
                modifier         = Modifier
                    .size(140.dp)
                    .drawBehind {
                        val stroke     = 14.dp.toPx()
                        val inset      = stroke / 2f
                        val arcSize    = Size(size.width - stroke, size.height - stroke)
                        val startAngle = -90f
                        val sweepFull  = 360f

                        // Track
                        drawArc(
                            color      = trackColor,
                            startAngle = startAngle,
                            sweepAngle = sweepFull,
                            useCenter  = false,
                            topLeft    = Offset(inset, inset),
                            size       = arcSize,
                            style      = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        // Progress — gradient green -> primary when healthy,
                        // flat aggressive red when at risk (a gradient here
                        // would soften the warning, which defeats the point)
                        if (isAtRisk) {
                            drawArc(
                                color      = AtRiskRed,
                                startAngle = startAngle,
                                sweepAngle = sweepFull * animatedPercent,
                                useCenter  = false,
                                topLeft    = Offset(inset, inset),
                                size       = arcSize,
                                style      = Stroke(width = stroke, cap = StrokeCap.Round),
                            )
                        } else {
                            drawArc(
                                brush      = Brush.linearGradient(
                                    colors = listOf(AttendanceGreen, primaryColor),
                                    start  = Offset(0f, 0f),
                                    end    = Offset(size.width, size.height),
                                ),
                                startAngle = startAngle,
                                sweepAngle = sweepFull * animatedPercent,
                                useCenter  = false,
                                topLeft    = Offset(inset, inset),
                                size       = arcSize,
                                style      = Stroke(width = stroke, cap = StrokeCap.Round),
                            )
                        }
                    }
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text       = "${percent.toInt()}%",
                        style      = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color      = if (isAtRisk) AtRiskRed
                        else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text  = "overall",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Breakdown row
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StatPill(label = "Present",   value = present,   color = Color(0xFF4CAF50))
                StatPill(label = "Absent",    value = absent,    color = MaterialTheme.colorScheme.error)
                StatPill(label = "Cancelled", value = cancelled, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(10.dp))

            // Customize Total chip
            AssistChip(
                onClick = onCustomizeTotal,
                label   = {
                    Text(
                        totalFilterLabel ?: "Customize Total",
                        style = MaterialTheme.typography.labelSmall,
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )

            // At-risk warning
            if (isAtRisk) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AtRiskRedContainer,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier          = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint               = OnAtRiskRedContainer,
                            modifier           = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Below ${target}% target",
                            style = MaterialTheme.typography.labelMedium,
                            color = OnAtRiskRedContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: Int, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text       = "$value",
            style      = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color      = color,
        )
        Text(
            text  = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ── Today's schedule card ─────────────────────────────────────────────────────

@Composable
private fun TodayScheduleCard(sessions: List<TodaySession>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Today,
                    contentDescription = null,
                    tint               = MaterialTheme.colorScheme.primary,
                    modifier           = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Today's Classes",
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Spacer(Modifier.height(12.dp))

            sessions.forEach { session ->
                val sessionColor = runCatching {
                    Color(android.graphics.Color.parseColor(session.colorHex))
                }.getOrDefault(MaterialTheme.colorScheme.primary)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier          = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(sessionColor)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        session.subjectName,
                        style    = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${session.startTime} – ${session.endTime}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ── Quick stats row ───────────────────────────────────────────────────────────

@Composable
private fun QuickStatsRow(pendingTasks: Int, streak: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier              = Modifier.fillMaxWidth(),
    ) {
        QuickStatCard(
            icon    = Icons.Outlined.Assignment,
            label   = "Pending Tasks",
            value   = "$pendingTasks",
            color   = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.weight(1f),
        )
        QuickStatCard(
            icon    = Icons.Outlined.Whatshot,
            label   = "Day Streak",
            value   = "$streak",
            color   = Color(0xFFFFA726),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickStatCard(
    icon:     androidx.compose.ui.graphics.vector.ImageVector,
    label:    String,
    value:    String,
    color:    Color,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape    = RoundedCornerShape(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier          = Modifier.padding(14.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier         = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(color.copy(alpha = 0.12f)),
            ) {
                Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    value,
                    style      = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ── Subject attendance card ───────────────────────────────────────────────────

@Composable
private fun SubjectAttendanceCard(
    summary: SubjectSummary,
    target:  Int,
    onClick: () -> Unit,
) {
    val subjectColor = runCatching {
        Color(android.graphics.Color.parseColor(summary.subject.colorHex))
    }.getOrDefault(MaterialTheme.colorScheme.primary)

    val animatedPercent by animateFloatAsState(
        targetValue   = summary.percentage / 100f,
        animationSpec = tween(600, easing = EaseOutCubic),
        label         = "subject_bar_${summary.subject.id}",
    )

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape    = RoundedCornerShape(14.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {

            // Top row: color chip + name + percentage
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier         = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(subjectColor.copy(alpha = 0.20f)),
                ) {
                    Text(
                        text       = summary.subject.shortName,
                        style      = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color      = subjectColor,
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        summary.subject.name,
                        style      = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines   = 1,
                        overflow   = TextOverflow.Ellipsis,
                    )
                    val totalTag = when (summary.subject.type) {
                        SubjectType.LECTURE -> if (!summary.subject.includeLecInTotal) "Excluded" else null
                        SubjectType.LAB     -> if (!summary.subject.includeLabInTotal) "Excluded" else null
                        SubjectType.BOTH    -> when {
                            !summary.subject.includeLecInTotal && !summary.subject.includeLabInTotal -> "Excluded"
                            summary.subject.includeLecInTotal && !summary.subject.includeLabInTotal -> "Lec only in total"
                            !summary.subject.includeLecInTotal && summary.subject.includeLabInTotal -> "Lab only in total"
                            else -> null
                        }
                    }
                    Text(
                        buildString {
                            append("${summary.present}P  •  ${summary.absent}A")
                            if (totalTag != null) append("  •  $totalTag")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    "${summary.percentage.toInt()}%",
                    style      = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color      = when {
                        summary.isAtRisk -> AtRiskRed
                        else             -> subjectColor
                    },
                )

                Icon(
                    Icons.Default.ChevronRight, null,
                    tint     = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            Spacer(Modifier.height(10.dp))

            // Progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedPercent)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            if (summary.isAtRisk) SolidColor(AtRiskRed)
                            else Brush.horizontalGradient(
                                listOf(AttendanceGreen, subjectColor)
                            )
                        )
                )
            }

            // Skip / recover hint
            Spacer(Modifier.height(8.dp))
            if (summary.isAtRisk && summary.mustAttend > 0) {
                Text(
                    "Attend ${summary.mustAttend} more to reach ${target}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = AtRiskRed,
                )
            } else if (summary.canSkip > 0) {
                Text(
                    "Safe to skip ${summary.canSkip} more",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Lec / Lab split for BOTH-type subjects
            if (summary.lecStats != null && summary.labStats != null) {
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SplitChip(
                        label      = "Lec",
                        percentage = summary.lecStats.percentage,
                        isAtRisk   = summary.lecStats.isAtRisk,
                        color      = subjectColor,
                        modifier   = Modifier.weight(1f),
                    )
                    SplitChip(
                        label      = "Lab",
                        percentage = summary.labStats.percentage,
                        isAtRisk   = summary.labStats.isAtRisk,
                        color      = subjectColor,
                        modifier   = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SplitChip(
    label:      String,
    percentage: Float,
    isAtRisk:   Boolean,
    color:      Color,
    modifier:   Modifier = Modifier,
) {
    val chipColor = if (isAtRisk) AtRiskRedContainer
    else color.copy(alpha = 0.16f)
    val textColor = if (isAtRisk) OnAtRiskRedContainer
    else color
    Surface(shape = RoundedCornerShape(6.dp), color = chipColor, modifier = modifier) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically,
            modifier              = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = textColor)
            Text(
                "${percentage.toInt()}%",
                style      = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color      = textColor,
            )
        }
    }
}

// ── Empty subjects hint ───────────────────────────────────────────────────────

@Composable
private fun EmptySubjectsHint(onManageSubjects: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = RoundedCornerShape(14.dp),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier            = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "No subjects yet",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onManageSubjects) {
                Text("Add Subjects")
            }
        }
    }
}

// ── Customize Total sheet ─────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomizeTotalSheet(
    subjects:       List<SubjectEntity>,
    onAllClasses:   () -> Unit,
    onLecturesOnly: () -> Unit,
    onToggle:       (SubjectEntity, Boolean, Boolean) -> Unit,
    onDismiss:      () -> Unit,
) {
    val allIncluded = subjects.isNotEmpty() && subjects.all { it.includeLecInTotal && it.includeLabInTotal }
    val lecOnly     = subjects.isNotEmpty() && subjects.all { it.includeLecInTotal && !it.includeLabInTotal }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier            = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Customize Total Attendance",
                style      = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Choose which subjects and session types count toward your overall percentage.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = allIncluded,
                    onClick  = onAllClasses,
                    label    = { Text("All Classes") },
                )
                FilterChip(
                    selected = lecOnly,
                    onClick  = onLecturesOnly,
                    label    = { Text("Lectures Only") },
                )
            }

            HorizontalDivider()

            LazyColumn(
                modifier            = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(subjects, key = { it.id }) { subject ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier          = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                subject.name,
                                style      = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines   = 1,
                                overflow   = TextOverflow.Ellipsis,
                            )
                            Text(
                                subject.type.name.lowercase().replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (subject.type == SubjectType.LECTURE || subject.type == SubjectType.BOTH) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Lec", style = MaterialTheme.typography.labelSmall)
                                Spacer(Modifier.width(4.dp))
                                Switch(
                                    checked         = subject.includeLecInTotal,
                                    onCheckedChange = { checked ->
                                        onToggle(subject, checked, subject.includeLabInTotal)
                                    },
                                )
                            }
                        }

                        if (subject.type == SubjectType.BOTH) {
                            Spacer(Modifier.width(8.dp))
                        }

                        if (subject.type == SubjectType.LAB || subject.type == SubjectType.BOTH) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Lab", style = MaterialTheme.typography.labelSmall)
                                Spacer(Modifier.width(4.dp))
                                Switch(
                                    checked         = subject.includeLabInTotal,
                                    onCheckedChange = { checked ->
                                        onToggle(subject, subject.includeLecInTotal, checked)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── Semester ended prompt ─────────────────────────────────────────────────────

@Composable
private fun SemesterEndedDialog(
    semesterName:  String,
    onExportJson:  () -> Unit,
    onExportCsv:   () -> Unit,
    onNewSemester: () -> Unit,
    onImportJson:  () -> Unit,
    onDismiss:     () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon  = { Icon(Icons.Outlined.Celebration, contentDescription = null) },
        title = { Text("Semester Completed") },
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "\"$semesterName\" has passed its end date. Your data stays archived on-device, or you can export a backup before starting the next semester.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick  = onExportJson,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Export JSON", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick  = onExportCsv,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Export CSV", style = MaterialTheme.typography.labelSmall)
                    }
                }
                OutlinedButton(
                    onClick  = onImportJson,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Import Semester Backup (JSON)")
                }
            }
        },
        confirmButton = {
            Button(onClick = onNewSemester) {
                Text("Create New Semester")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Later")
            }
        },
    )
}

// ── Notification Settings sheet ───────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationSettingsSheet(
    settings:              NotificationSettings,
    onToggleDailyMark:     (Boolean) -> Unit,
    onToggleTaskAlerts:    (Boolean) -> Unit,
    onToggleLowAttendance: (Boolean) -> Unit,
    onRunDigestNow:        () -> Unit,
    onDismiss:             () -> Unit,
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(AttendifyNotificationHelper.hasPermission(context))
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier            = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Notifications",
                style      = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )

            if (!hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier          = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                    ) {
                        Text(
                            "Notification permission is required on Android 13+.",
                            style    = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }) {
                            Text("Allow")
                        }
                    }
                }
            }

            NotifToggleRow(
                title    = "Daily Mark Reminder",
                subtitle = "Evening reminder if today's sessions are unmarked",
                checked  = settings.dailyMarkReminder,
                onChange = onToggleDailyMark,
            )
            NotifToggleRow(
                title    = "Tasks & Termwork Deadlines",
                subtitle = "Due today, overdue, and Submission Imminent alerts",
                checked  = settings.taskAlerts,
                onChange = onToggleTaskAlerts,
            )
            NotifToggleRow(
                title    = "Low Attendance Warnings",
                subtitle = "Alert when a subject drops below your target",
                checked  = settings.lowAttendanceAlerts,
                onChange = onToggleLowAttendance,
            )

            OutlinedButton(
                onClick  = onRunDigestNow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.NotificationsActive, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Check & Send Alerts Now")
            }
        }
    }
}

@Composable
private fun NotifToggleRow(
    title:    String,
    subtitle: String,
    checked:  Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier          = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}