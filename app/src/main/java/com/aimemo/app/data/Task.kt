package com.aimemo.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * 待办任务实体。
 * priority: 0=紧急重要 1=普通 2=不急；数字越小排在越前。
 */
@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String = "",
    val deadline: String = "",
    val priority: Int = 1,
    val source: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val done: Boolean = false,
    val doneAt: Long? = null,
    val imagePath: String = "",
    val comment: String = "",
    val commentStar: Boolean = false,
)

@Dao
interface TaskDao {
    @Insert
    suspend fun insert(task: Task): Long

    @Query("UPDATE tasks SET done = :done, doneAt = :doneAt WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean, doneAt: Long?)

    @Query("UPDATE tasks SET comment = :comment, commentStar = :star WHERE id = :id")
    suspend fun setComment(id: Long, comment: String, star: Boolean)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM tasks WHERE done = 0 ORDER BY priority ASC, deadline ASC, createdAt DESC")
    fun pending(): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE done = 0 ORDER BY priority ASC, deadline ASC, createdAt DESC")
    suspend fun pendingList(): List<Task>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun byId(id: Long): Task?

    @Query("SELECT * FROM tasks WHERE done = 1 ORDER BY doneAt DESC LIMIT 30")
    fun completed(): Flow<List<Task>>

    @Query("SELECT COUNT(*) FROM tasks WHERE done = 0")
    fun pendingCount(): Flow<Int>
}

@Database(entities = [Task::class], version = 3, exportSchema = false)
abstract class TaskDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    companion object {
        @Volatile
        private var instance: TaskDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN imagePath TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN comment TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE tasks ADD COLUMN commentStar INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun get(context: Context): TaskDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TaskDatabase::class.java,
                    "aimemo.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
    }
}
