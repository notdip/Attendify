package com.dip.attendify.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.dip.attendify.data.db.AppDatabase
import com.dip.attendify.data.db.dao.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE subjects ADD COLUMN includeLecInTotal INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE subjects ADD COLUMN includeLabInTotal INTEGER NOT NULL DEFAULT 1")

            // Rebuild tasks table to drop manual priority column and add termwork template fields
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS `tasks_new` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `semesterId` INTEGER NOT NULL,
                    `subjectId` INTEGER NOT NULL,
                    `title` TEXT NOT NULL,
                    `type` TEXT NOT NULL,
                    `dueDate` INTEGER,
                    `status` TEXT NOT NULL,
                    `note` TEXT,
                    `templateGroup` TEXT,
                    `submissionMode` TEXT,
                    `orderIndex` INTEGER NOT NULL DEFAULT 0,
                    `isClampedToSemEnd` INTEGER NOT NULL DEFAULT 0,
                    FOREIGN KEY(`semesterId`) REFERENCES `semesters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
            """.trimIndent())
            db.execSQL("""
                INSERT INTO `tasks_new` (`id`, `semesterId`, `subjectId`, `title`, `type`, `dueDate`, `status`, `note`)
                SELECT `id`, `semesterId`, `subjectId`, `title`, `type`, `dueDate`, `status`, `note` FROM `tasks`
            """.trimIndent())
            db.execSQL("DROP TABLE `tasks`")
            db.execSQL("ALTER TABLE `tasks_new` RENAME TO `tasks`")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_semesterId` ON `tasks` (`semesterId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_subjectId` ON `tasks` (`subjectId`)")
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "attendify.db",
        )
            .addMigrations(MIGRATION_1_2)
            .build()

    @Provides fun provideSemesterDao(db: AppDatabase): SemesterDao         = db.semesterDao()
    @Provides fun provideSubjectDao(db: AppDatabase): SubjectDao            = db.subjectDao()
    @Provides fun provideTimeSlotDao(db: AppDatabase): TimeSlotDao          = db.timeSlotDao()
    @Provides fun provideTimetableDao(db: AppDatabase): TimetableDao        = db.timetableDao()
    @Provides fun provideAttendanceDao(db: AppDatabase): AttendanceDao      = db.attendanceDao()
    @Provides fun provideTaskDao(db: AppDatabase): TaskDao                  = db.taskDao()
    @Provides fun provideAcademicEventDao(db: AppDatabase): AcademicEventDao = db.academicEventDao()
}