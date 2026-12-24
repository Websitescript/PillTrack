package com.pilltack.app.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "medicines")
data class Medicine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val form: String = "Tablet",
    val strength: String = "",
    val unit: String = "mg",
    val shape: Int = 0,
    val colorLeft: Int,
    val colorRight: Int,
    val colorBg: Int,
    val notes: String = "",
    val scheduleType: String = "DAILY",   // DAILY, WEEKDAYS, INTERVAL, DATES, AS_NEEDED
    val weekdays: Int = 0,                // bit0 = Monday ... bit6 = Sunday
    @ColumnInfo(defaultValue = "2") val intervalDays: Int = 2,            // INTERVAL: every N days counted from startDate (2 = alternate days)
    val dates: String = "",               // csv of epoch days
    val times: String = "08:00",          // csv of HH:mm
    val doseAmount: Int = 1,
    val startDate: Long,                  // epoch day
    val durationType: String = "ONGOING", // ONGOING, DAYS, END_DATE, DOSES
    val durationDays: Int = 0,
    val endDate: Long = 0,
    val totalDoses: Int = 0,
    val status: String = "ACTIVE",        // ACTIVE, PAUSED, COMPLETED
    val pillsLeft: Int = -1,
    val refillAt: Int = -1,
    val activeFrom: Long,                 // millis; schedule counts from here (set on create/edit/reactivate)
    @ColumnInfo(defaultValue = "''") val mealNote: String = "",  // "", BEFORE_FOOD, AFTER_FOOD, WITH_FOOD, EMPTY
    @ColumnInfo(defaultValue = "''") val barcode: String = ""    // scanned pack code, lets the app recognise the pack again
)

@Entity(tableName = "doses", indices = [Index(value = ["medicineId", "scheduledAt"], unique = true)])
data class Dose(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicineId: Long,
    val scheduledAt: Long,
    val status: String = "PENDING",       // PENDING, TAKEN, SKIPPED, MISSED
    val actualAt: Long = 0,
    val medName: String,                  // snapshot so history survives edits/deletes
    val medDetail: String = ""
)

@Dao
interface MedicineDao {
    @Insert suspend fun insert(m: Medicine): Long
    @Update suspend fun update(m: Medicine)
    @Delete suspend fun delete(m: Medicine)
    @Query("SELECT * FROM medicines ORDER BY id DESC") fun all(): Flow<List<Medicine>>
    @Query("SELECT * FROM medicines") suspend fun allNow(): List<Medicine>
    @Query("SELECT * FROM medicines WHERE id = :id") suspend fun get(id: Long): Medicine?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(m: Medicine)
    @Query("DELETE FROM medicines") suspend fun clear()
}

@Dao
interface DoseDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(d: Dose): Long
    @Update suspend fun update(d: Dose)
    @Query("SELECT * FROM doses WHERE id = :id") suspend fun get(id: Long): Dose?
    @Query("SELECT * FROM doses WHERE medicineId = :mid AND scheduledAt = :t") suspend fun find(mid: Long, t: Long): Dose?
    @Query("SELECT COUNT(*) FROM doses WHERE medicineId = :mid AND scheduledAt >= :from") suspend fun countFor(mid: Long, from: Long): Int
    @Query("SELECT COUNT(*) FROM doses WHERE medicineId = :mid AND status = 'PENDING'") suspend fun pendingFor(mid: Long): Int
    @Query("SELECT * FROM doses WHERE status = 'PENDING' AND scheduledAt < :before") suspend fun stalePending(before: Long): List<Dose>
    @Query("SELECT * FROM doses WHERE status = 'PENDING' ORDER BY scheduledAt LIMIT 1") suspend fun firstPending(): Dose?
    @Query("SELECT * FROM doses ORDER BY scheduledAt DESC") fun allFlow(): Flow<List<Dose>>
    @Query("SELECT * FROM doses ORDER BY scheduledAt") suspend fun allNow(): List<Dose>
    @Query("DELETE FROM doses") suspend fun clear()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(d: Dose)
}

@Database(entities = [Medicine::class, Dose::class], version = 4, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun meds(): MedicineDao
    abstract fun doses(): DoseDao
}

/** v1 -> v2: adds the "every N days" column. Existing medicines and history are kept. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE medicines ADD COLUMN intervalDays INTEGER NOT NULL DEFAULT 2")
    }
}

/** v2 -> v3: adds the meal note (before / after food). Existing data is kept. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE medicines ADD COLUMN mealNote TEXT NOT NULL DEFAULT ''")
    }
}

/** v3 -> v4: adds the scanned barcode. Existing data is kept. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE medicines ADD COLUMN barcode TEXT NOT NULL DEFAULT ''")
    }
}
