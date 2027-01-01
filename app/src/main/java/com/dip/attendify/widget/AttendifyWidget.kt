package com.dip.attendify.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.dip.attendify.MainActivity
import com.dip.attendify.core.SemesterManager
import com.dip.attendify.data.entity.TaskStatus
import com.dip.attendify.data.repository.SubjectRepository
import com.dip.attendify.data.repository.TaskRepository
import com.dip.attendify.data.repository.TimetableRepository
import com.dip.attendify.domain.TaskScheduler
import com.dip.attendify.domain.TaskUrgency
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class AttendifyWidget : GlanceAppWidget() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WidgetEntryPoint {
        fun semesterManager(): SemesterManager
        fun timetableRepo(): TimetableRepository
        fun subjectRepo(): SubjectRepository
        fun taskRepo(): TaskRepository
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val ep = EntryPointAccessors.fromApplication(
            context.applicationContext,
            WidgetEntryPoint::class.java,
        )

        val semester = ep.semesterManager().getActiveSemester()
        val today = LocalDate.now()
        val nowTime = LocalTime.now()

        var sessionTitle = "No active semester"
        var sessionSubtitle = "Tap to set up Attendify"
        var taskLines = emptyList<Pair<String, String>>()

        if (semester != null) {
            val semEnd = LocalDate.ofEpochDay(semester.endDate)
            val subjects = ep.subjectRepo().getAll().associateBy { it.id }
            val slots = ep.timetableRepo().getAllSlots().associateBy { it.id }
            val entries = ep.timetableRepo().getEntriesForDay(semester.id, today.dayOfWeek.value)
                .sortedBy { slots[it.startSlotId]?.slotOrder ?: Int.MAX_VALUE }

            // Find current or next upcoming session today
            val nextEntry = entries.firstOrNull { entry ->
                val endStr = slots[entry.endSlotId]?.endTime ?: return@firstOrNull false
                val endTime = runCatching { LocalTime.parse(endStr) }.getOrNull() ?: return@firstOrNull false
                !endTime.isBefore(nowTime)
            }

            val allPending = ep.taskRepo().observePending(semester.id).first()

            if (nextEntry != null) {
                val sub = subjects[nextEntry.subjectId]
                val sTime = slots[nextEntry.startSlotId]?.startTime ?: ""
                val eTime = slots[nextEntry.endSlotId]?.endTime ?: ""
                val kind = if (nextEntry.startSlotId != nextEntry.endSlotId) "Lab" else "Lecture"
                sessionTitle = sub?.name ?: "Class"
                sessionSubtitle = "$sTime – $eTime • $kind"

                val subTasks = allPending
                    .filter { it.subjectId == nextEntry.subjectId }
                    .sortedBy { TaskScheduler.computeUrgency(it, today, semEnd).sortOrder }
                    .take(3)

                taskLines = subTasks.map { task ->
                    val urg = TaskScheduler.computeUrgency(task, today, semEnd)
                    val tag = when (urg) {
                        TaskUrgency.OVERDUE,
                        TaskUrgency.DUE_TODAY,
                        TaskUrgency.SUBMISSION_IMMINENT -> urg.label
                        else -> task.dueDate?.let {
                            LocalDate.ofEpochDay(it).format(DateTimeFormatter.ofPattern("dd MMM"))
                        } ?: "Pending"
                    }
                    task.title to tag
                }
            } else {
                sessionTitle = if (entries.isEmpty()) "No classes today" else "All classes done"
                sessionSubtitle = semester.name

                val urgentTasks = allPending
                    .filter { it.status != TaskStatus.DONE }
                    .sortedBy { TaskScheduler.computeUrgency(it, today, semEnd).sortOrder }
                    .take(3)

                taskLines = urgentTasks.map { task ->
                    val subShort = subjects[task.subjectId]?.shortName ?: ""
                    val urg = TaskScheduler.computeUrgency(task, today, semEnd)
                    val tag = if (urg == TaskUrgency.OVERDUE || urg == TaskUrgency.DUE_TODAY || urg == TaskUrgency.SUBMISSION_IMMINENT) {
                        urg.label
                    } else {
                        task.dueDate?.let {
                            LocalDate.ofEpochDay(it).format(DateTimeFormatter.ofPattern("dd MMM"))
                        } ?: "Pending"
                    }
                    (if (subShort.isNotBlank()) "$subShort: ${task.title}" else task.title) to tag
                }
            }
        }

        val launchIntent = Intent(context, MainActivity::class.java)

        provideContent {
            GlanceTheme {
                WidgetContent(
                    dateLabel = today.format(DateTimeFormatter.ofPattern("EEE, d MMM")),
                    sessionTitle = sessionTitle,
                    sessionSubtitle = sessionSubtitle,
                    taskLines = taskLines,
                    onClickIntent = launchIntent,
                )
            }
        }
    }
}

@Composable
private fun WidgetContent(
    dateLabel: String,
    sessionTitle: String,
    sessionSubtitle: String,
    taskLines: List<Pair<String, String>>,
    onClickIntent: Intent,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .padding(14.dp)
            .clickable(actionStartActivity(onClickIntent)),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Horizontal.Start,
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "Attendify",
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(GlanceModifier.defaultWeight())
            Text(
                text = dateLabel,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp,
                ),
            )
        }

        Spacer(GlanceModifier.height(6.dp))

        Text(
            text = sessionTitle,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Text(
            text = sessionSubtitle,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 12.sp,
            ),
            maxLines = 1,
        )

        Spacer(GlanceModifier.height(8.dp))

        if (taskLines.isEmpty()) {
            Text(
                text = "No pending tasks",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp,
                ),
            )
        } else {
            taskLines.forEach { (title, tag) ->
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.Vertical.CenterVertically,
                ) {
                    Text(
                        text = "• $title",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 12.sp,
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = tag,
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
