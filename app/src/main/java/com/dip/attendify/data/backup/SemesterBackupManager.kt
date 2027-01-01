package com.dip.attendify.data.backup

import com.dip.attendify.core.SemesterManager
import com.dip.attendify.data.entity.*
import com.dip.attendify.data.repository.*
import com.dip.attendify.domain.CsvTimetableParser
import com.dip.attendify.ui.theme.subjectColorPalette
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SemesterBackupManager @Inject constructor(
    private val semesterManager: SemesterManager,
    private val subjectRepo: SubjectRepository,
    private val timetableRepo: TimetableRepository,
    private val attendanceRepo: AttendanceRepository,
    private val taskRepo: TaskRepository,
    private val eventRepo: AcademicEventRepository,
) {

    suspend fun exportSemesterJson(semester: SemesterEntity): String {
        val subjects = subjectRepo.getAll()
        val slots = timetableRepo.getAllSlots()
        val entries = timetableRepo.observeFullTimetable(semester.id).first()
        val attendance = attendanceRepo.getAllForSemester(semester.id)
        val tasks = taskRepo.observeAllForSemester(semester.id).first()
        val events = eventRepo.observeAll(semester.id).first()

        val root = JSONObject().apply {
            put("schemaVersion", 2)
            put("exportedAt", LocalDate.now().toString())

            put("semester", JSONObject().apply {
                put("name", semester.name)
                put("startDate", semester.startDate)
                put("endDate", semester.endDate)
                put("targetAttendancePercent", semester.targetAttendancePercent)
                put("warningBufferPercent", semester.warningBufferPercent)
            })

            put("subjects", JSONArray().apply {
                subjects.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id)
                        put("name", s.name)
                        put("shortName", s.shortName)
                        put("colorHex", s.colorHex)
                        put("type", s.type.name)
                        put("includeLecInTotal", s.includeLecInTotal)
                        put("includeLabInTotal", s.includeLabInTotal)
                    })
                }
            })

            put("timeSlots", JSONArray().apply {
                slots.forEach { slot ->
                    put(JSONObject().apply {
                        put("id", slot.id)
                        put("startTime", slot.startTime)
                        put("endTime", slot.endTime)
                        put("slotOrder", slot.slotOrder)
                    })
                }
            })

            put("timetableEntries", JSONArray().apply {
                entries.forEach { e ->
                    put(JSONObject().apply {
                        put("dayOfWeek", e.dayOfWeek)
                        put("subjectId", e.subjectId)
                        put("startSlotId", e.startSlotId)
                        put("endSlotId", e.endSlotId)
                    })
                }
            })

            put("attendance", JSONArray().apply {
                attendance.forEach { a ->
                    put(JSONObject().apply {
                        put("subjectId", a.subjectId)
                        put("date", a.date)
                        put("dayOfWeek", a.dayOfWeek)
                        put("startSlotId", a.startSlotId)
                        put("endSlotId", a.endSlotId)
                        put("sessionType", a.sessionType.name)
                        put("status", a.status.name)
                        put("note", a.note)
                    })
                }
            })

            put("tasks", JSONArray().apply {
                tasks.forEach { t ->
                    put(JSONObject().apply {
                        put("subjectId", t.subjectId)
                        put("title", t.title)
                        put("type", t.type.name)
                        put("dueDate", t.dueDate)
                        put("status", t.status.name)
                        put("note", t.note)
                        put("templateGroup", t.templateGroup)
                        put("submissionMode", t.submissionMode?.name)
                        put("orderIndex", t.orderIndex)
                        put("isClampedToSemEnd", t.isClampedToSemEnd)
                    })
                }
            })

            put("academicEvents", JSONArray().apply {
                events.forEach { ev ->
                    put(JSONObject().apply {
                        put("title", ev.title)
                        put("date", ev.date)
                        put("endDate", ev.endDate)
                        put("type", ev.type.name)
                        put("note", ev.note)
                    })
                }
            })
        }

        return root.toString(2)
    }

    suspend fun exportSemesterCsv(semester: SemesterEntity): String {
        val subjects = subjectRepo.getAll().associateBy { it.id }
        val slots = timetableRepo.getAllSlots().associateBy { it.id }
        val attendance = attendanceRepo.getAllForSemester(semester.id)
        val tasks = taskRepo.observeAllForSemester(semester.id).first()
        val fmt = DateTimeFormatter.ISO_LOCAL_DATE

        return buildString {
            appendLine("# Attendify Semester Export: ${escapeCsv(semester.name)}")
            appendLine("# Dates: ${LocalDate.ofEpochDay(semester.startDate)} to ${LocalDate.ofEpochDay(semester.endDate)}")
            appendLine()
            appendLine("[ATTENDANCE]")
            appendLine("Date,Day,StartTime,EndTime,Subject,ShortName,SessionType,Status,Note")
            attendance.forEach { a ->
                val sub = subjects[a.subjectId]
                val sTime = slots[a.startSlotId]?.startTime ?: ""
                val eTime = slots[a.endSlotId]?.endTime ?: ""
                appendLine(
                    listOf(
                        LocalDate.ofEpochDay(a.date).format(fmt),
                        a.dayOfWeek.toString(),
                        sTime,
                        eTime,
                        escapeCsv(sub?.name ?: "Unknown"),
                        escapeCsv(sub?.shortName ?: ""),
                        a.sessionType.name,
                        a.status.name,
                        escapeCsv(a.note ?: ""),
                    ).joinToString(",")
                )
            }
            appendLine()
            appendLine("[TASKS]")
            appendLine("Subject,Title,Type,Status,DueDate,TemplateGroup,ClampedToSemEnd,Note")
            tasks.forEach { t ->
                val sub = subjects[t.subjectId]
                val due = t.dueDate?.let { LocalDate.ofEpochDay(it).format(fmt) } ?: ""
                appendLine(
                    listOf(
                        escapeCsv(sub?.name ?: "Unknown"),
                        escapeCsv(t.title),
                        t.type.name,
                        t.status.name,
                        due,
                        escapeCsv(t.templateGroup ?: ""),
                        t.isClampedToSemEnd.toString(),
                        escapeCsv(t.note ?: ""),
                    ).joinToString(",")
                )
            }
        }
    }

    suspend fun importSemesterJson(jsonText: String): Result<String> = runCatching {
        val root = JSONObject(jsonText)
        val semObj = root.getJSONObject("semester")
        val semName = semObj.getString("name")
        val newSemId = semesterManager.createSemester(
            name = semName,
            startDate = semObj.getLong("startDate"),
            endDate = semObj.getLong("endDate"),
            targetPercent = semObj.optInt("targetAttendancePercent", 75),
            warningBuffer = semObj.optInt("warningBufferPercent", 5),
        ).toInt()

        // Subjects: match by name if already present, otherwise insert
        val existingSubjects = subjectRepo.getAll().associateBy { it.name.lowercase() }
        val subjectIdMap = mutableMapOf<Int, Int>()
        val subArr = root.optJSONArray("subjects") ?: JSONArray()
        for (i in 0 until subArr.length()) {
            val obj = subArr.getJSONObject(i)
            val oldId = obj.getInt("id")
            val name = obj.getString("name")
            val match = existingSubjects[name.lowercase()]
            val newId = if (match != null) {
                subjectRepo.update(
                    match.copy(
                        includeLecInTotal = obj.optBoolean("includeLecInTotal", true),
                        includeLabInTotal = obj.optBoolean("includeLabInTotal", true),
                    )
                )
                match.id
            } else {
                subjectRepo.insert(
                    SubjectEntity(
                        name = name,
                        shortName = obj.getString("shortName"),
                        colorHex = obj.getString("colorHex"),
                        type = SubjectType.valueOf(obj.getString("type")),
                        includeLecInTotal = obj.optBoolean("includeLecInTotal", true),
                        includeLabInTotal = obj.optBoolean("includeLabInTotal", true),
                    )
                ).toInt()
            }
            subjectIdMap[oldId] = newId
        }

        // TimeSlots: match by (startTime, endTime) or insert
        val existingSlots = timetableRepo.getAllSlots().toMutableList()
        val slotIdMap = mutableMapOf<Int, Int>()
        val slotArr = root.optJSONArray("timeSlots") ?: JSONArray()
        var nextOrder = (existingSlots.maxOfOrNull { it.slotOrder } ?: 0) + 1
        for (i in 0 until slotArr.length()) {
            val obj = slotArr.getJSONObject(i)
            val oldId = obj.getInt("id")
            val start = obj.getString("startTime")
            val end = obj.getString("endTime")
            val match = existingSlots.find { it.startTime == start && it.endTime == end }
            if (match != null) {
                slotIdMap[oldId] = match.id
            } else {
                timetableRepo.insertAllSlots(
                    listOf(
                        TimeSlotEntity(
                            startTime = start,
                            endTime = end,
                            slotOrder = obj.optInt("slotOrder", nextOrder++),
                        )
                    )
                )
                val inserted = timetableRepo.getAllSlots().find { it.startTime == start && it.endTime == end }
                if (inserted != null) {
                    existingSlots.add(inserted)
                    slotIdMap[oldId] = inserted.id
                }
            }
        }

        // Timetable Entries
        val ttArr = root.optJSONArray("timetableEntries") ?: JSONArray()
        val entriesToInsert = mutableListOf<TimetableEntryEntity>()
        for (i in 0 until ttArr.length()) {
            val obj = ttArr.getJSONObject(i)
            val subId = subjectIdMap[obj.getInt("subjectId")] ?: continue
            val startId = slotIdMap[obj.getInt("startSlotId")] ?: continue
            val endId = slotIdMap[obj.getInt("endSlotId")] ?: continue
            entriesToInsert.add(
                TimetableEntryEntity(
                    semesterId = newSemId,
                    dayOfWeek = obj.getInt("dayOfWeek"),
                    subjectId = subId,
                    startSlotId = startId,
                    endSlotId = endId,
                )
            )
        }
        if (entriesToInsert.isNotEmpty()) {
            timetableRepo.insertAll(entriesToInsert)
        }

        // Attendance
        val attArr = root.optJSONArray("attendance") ?: JSONArray()
        for (i in 0 until attArr.length()) {
            val obj = attArr.getJSONObject(i)
            val subId = subjectIdMap[obj.getInt("subjectId")] ?: continue
            val startId = slotIdMap[obj.getInt("startSlotId")] ?: continue
            val endId = slotIdMap[obj.getInt("endSlotId")] ?: continue
            attendanceRepo.upsert(
                AttendanceEntity(
                    semesterId = newSemId,
                    subjectId = subId,
                    date = obj.getLong("date"),
                    dayOfWeek = obj.getInt("dayOfWeek"),
                    startSlotId = startId,
                    endSlotId = endId,
                    sessionType = SessionType.valueOf(obj.optString("sessionType", "REGULAR")),
                    status = AttendanceStatus.valueOf(obj.getString("status")),
                    note = obj.optString("note").takeIf { it.isNotBlank() && it != "null" },
                )
            )
        }

        // Tasks
        val taskArr = root.optJSONArray("tasks") ?: JSONArray()
        val tasksToInsert = mutableListOf<TaskEntity>()
        for (i in 0 until taskArr.length()) {
            val obj = taskArr.getJSONObject(i)
            val subId = subjectIdMap[obj.getInt("subjectId")] ?: continue
            val due = if (obj.isNull("dueDate")) null else obj.getLong("dueDate")
            val modeStr = obj.optString("submissionMode").takeIf { it.isNotBlank() && it != "null" }
            tasksToInsert.add(
                TaskEntity(
                    semesterId = newSemId,
                    subjectId = subId,
                    title = obj.getString("title"),
                    type = TaskType.valueOf(obj.optString("type", "OTHER")),
                    dueDate = due,
                    status = TaskStatus.valueOf(obj.optString("status", "PENDING")),
                    note = obj.optString("note").takeIf { it.isNotBlank() && it != "null" },
                    templateGroup = obj.optString("templateGroup").takeIf { it.isNotBlank() && it != "null" },
                    submissionMode = modeStr?.let { runCatching { SubmissionMode.valueOf(it) }.getOrNull() },
                    orderIndex = obj.optInt("orderIndex", 0),
                    isClampedToSemEnd = obj.optBoolean("isClampedToSemEnd", false),
                )
            )
        }
        if (tasksToInsert.isNotEmpty()) {
            taskRepo.insertAll(tasksToInsert)
        }

        // Academic Events
        val evArr = root.optJSONArray("academicEvents") ?: JSONArray()
        for (i in 0 until evArr.length()) {
            val obj = evArr.getJSONObject(i)
            val endD = if (obj.isNull("endDate")) null else obj.getLong("endDate")
            eventRepo.insert(
                AcademicEventEntity(
                    semesterId = newSemId,
                    title = obj.getString("title"),
                    date = obj.getLong("date"),
                    endDate = endD,
                    type = AcademicEventType.valueOf(obj.optString("type", "OTHER")),
                    note = obj.optString("note").takeIf { it.isNotBlank() && it != "null" },
                )
            )
        }

        semName
    }

    suspend fun importTimetableCsv(csvText: String): Result<Int> = runCatching {
        val semester = semesterManager.getActiveSemester()
            ?: error("Create or select a semester before importing a timetable CSV")

        val parsed = CsvTimetableParser.parse(csvText)
        if (parsed.rows.isEmpty()) {
            error(parsed.errors.firstOrNull() ?: "No valid rows found in CSV")
        }

        val subjectsByName = subjectRepo.getAll().associateBy { it.name.lowercase() }.toMutableMap()
        val slots = timetableRepo.getAllSlots().toMutableList()
        var nextOrder = (slots.maxOfOrNull { it.slotOrder } ?: 0) + 1
        var colorIdx = subjectsByName.size

        val entries = mutableListOf<TimetableEntryEntity>()
        for (row in parsed.rows) {
            val subject = subjectsByName[row.subjectName.lowercase()] ?: run {
                val color = subjectColorPalette[colorIdx++ % subjectColorPalette.size]
                val newId = subjectRepo.insert(
                    SubjectEntity(
                        name = row.subjectName,
                        shortName = row.shortName,
                        colorHex = color,
                        type = row.subjectType,
                    )
                ).toInt()
                SubjectEntity(
                    id = newId,
                    name = row.subjectName,
                    shortName = row.shortName,
                    colorHex = color,
                    type = row.subjectType,
                ).also { subjectsByName[row.subjectName.lowercase()] = it }
            }

            val slot = slots.find { it.startTime == row.startTime && it.endTime == row.endTime } ?: run {
                timetableRepo.insertAllSlots(
                    listOf(
                        TimeSlotEntity(
                            startTime = row.startTime,
                            endTime = row.endTime,
                            slotOrder = nextOrder++,
                        )
                    )
                )
                val inserted = timetableRepo.getAllSlots()
                    .find { it.startTime == row.startTime && it.endTime == row.endTime }
                    ?: error("Failed to create time slot ${row.startTime}-${row.endTime}")
                slots.add(inserted)
                inserted
            }

            entries.add(
                TimetableEntryEntity(
                    semesterId = semester.id,
                    dayOfWeek = row.dayOfWeek,
                    subjectId = subject.id,
                    startSlotId = slot.id,
                    endSlotId = slot.id,
                )
            )
        }

        timetableRepo.insertAll(entries)
        entries.size
    }

    private fun escapeCsv(value: String): String {
        val clean = value.replace("\n", " ").replace("\r", " ")
        return if (clean.contains(",") || clean.contains("\"")) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }
}
