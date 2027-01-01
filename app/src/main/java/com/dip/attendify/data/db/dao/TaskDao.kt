package com.dip.attendify.data.db.dao

import androidx.room.*
import com.dip.attendify.data.entity.TaskEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: TaskEntity): Long

    @Update
    suspend fun update(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("UPDATE tasks SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Int, status: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<TaskEntity>): List<Long>

    @Query("SELECT * FROM tasks WHERE semesterId = :semId ORDER BY CASE WHEN dueDate IS NULL THEN 1 ELSE 0 END, dueDate ASC, orderIndex ASC, id ASC")
    fun observeAllForSemester(semId: Int): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE semesterId = :semId AND subjectId = :subjectId ORDER BY CASE WHEN dueDate IS NULL THEN 1 ELSE 0 END, dueDate ASC, orderIndex ASC, id ASC")
    fun observeForSubject(semId: Int, subjectId: Int): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE semesterId = :semId AND status != 'DONE' ORDER BY CASE WHEN dueDate IS NULL THEN 1 ELSE 0 END, dueDate ASC, orderIndex ASC, id ASC")
    fun observePending(semId: Int): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE semesterId = :semId AND subjectId = :subjectId AND templateGroup = :group ORDER BY orderIndex ASC, id ASC")
    suspend fun getTemplateGroupTasks(semId: Int, subjectId: Int, group: String): List<TaskEntity>
}