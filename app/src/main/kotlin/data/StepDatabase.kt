package app.stepduel.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import app.stepduel.steps.MinuteSteps
import app.stepduel.steps.SensorDay
import app.stepduel.steps.SensorReading
import app.stepduel.steps.SensorSpan
import app.stepduel.steps.mergeMinutes
import app.stepduel.steps.sensorSpan
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "step_minutes")
data class StepMinuteRow(@PrimaryKey val minute: Long, val steps: Int, val meters: Double?)

@Entity(tableName = "sensor_spans")
data class SensorSpanRow(@PrimaryKey(autoGenerate = true) val id: Long, val fromMinute: Long, val toMinute: Long, val steps: Int)

/** Only one row: the latest reading of the phone's step counter. */
@Entity(tableName = "sensor_reading")
data class SensorReadingRow(@PrimaryKey val id: Int, val timeMs: Long, val counter: Long, val bootCount: Int, val bootedAtMs: Long)

@Dao
abstract class StepDao {
    @Query("SELECT * FROM step_minutes WHERE minute >= :from AND minute < :to ORDER BY minute")
    abstract fun observe(from: Long, to: Long): Flow<List<StepMinuteRow>>

    /** One row per local calendar day, oldest first. */
    @Query("SELECT strftime('%Y-%m-%d', minute * 60, 'unixepoch', 'localtime') AS day, SUM(steps) AS steps FROM step_minutes GROUP BY day ORDER BY day")
    abstract fun observeDays(): Flow<List<DayRow>>

    @Query("SELECT TOTAL(COALESCE(meters, steps * :strideM)) FROM step_minutes")
    abstract fun observeLifetimeMeters(strideM: Double): Flow<Double>

    @Query("SELECT * FROM step_minutes WHERE minute >= :from AND minute < :to")
    protected abstract suspend fun load(from: Long, to: Long): List<StepMinuteRow>

    @Query("DELETE FROM step_minutes WHERE minute >= :from AND minute < :to")
    protected abstract suspend fun clear(from: Long, to: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insert(rows: List<StepMinuteRow>)

    @Query("SELECT * FROM sensor_spans WHERE fromMinute >= :from AND toMinute <= :to")
    protected abstract suspend fun spans(from: Long, to: Long): List<SensorSpanRow>

    /** Start of the earliest sensor span that reaches past [from], if any. */
    @Query("SELECT MIN(fromMinute) FROM sensor_spans WHERE toMinute > :from")
    abstract suspend fun earliestSpan(from: Long): Long?

    @Insert protected abstract suspend fun insert(row: SensorSpanRow)

    @Query("SELECT * FROM sensor_reading WHERE id = 0")
    protected abstract suspend fun lastReading(): SensorReadingRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insert(row: SensorReadingRow)

    /** Remembers how far the phone's own counter moved since the last reading. */
    @Transaction
    open suspend fun addReading(now: SensorReading) {
        val last = lastReading()?.let { SensorReading(it.timeMs, it.counter, it.bootCount, it.bootedAtMs) }
        sensorSpan(last, now)?.let { insert(SensorSpanRow(0, it.fromMinute, it.toMinute, it.steps)) }
        insert(SensorReadingRow(0, now.timeMs, now.counter, now.bootCount, now.bootedAtMs))
    }

    /** One query, so the counter and the steps counted up to it always belong together. */
    @Query(
        """SELECT r.counter AS counter, (
            SELECT TOTAL(s.steps * 1.0 * (MIN(s.toMinute, :to) - MAX(s.fromMinute, :from)) / (s.toMinute - s.fromMinute))
            FROM sensor_spans s WHERE s.toMinute > :from AND s.fromMinute < :to
        ) AS steps FROM sensor_reading r WHERE r.id = 0""",
    )
    abstract fun observeSensorDay(from: Long, to: Long): Flow<SensorDay?>

    /**
     * [recorded] is everything the recorder knows between [fromMinute] and [toMinute]. It can be a few minutes late, so
     * sensor spans are only used to look for missing steps once they ended before [settledMinute].
     */
    @Transaction
    open suspend fun merge(fromMinute: Long, toMinute: Long, settledMinute: Long, recorded: List<MinuteSteps>) {
        val spans = spans(fromMinute, minOf(toMinute, settledMinute)).map { SensorSpan(it.fromMinute, it.toMinute, it.steps) }
        val merged = mergeMinutes(load(fromMinute, toMinute).map { it.toSteps() }, recorded, spans)
        clear(fromMinute, toMinute)
        insert(merged.map { StepMinuteRow(it.minute, it.steps, it.meters) })
    }
}

data class DayRow(val day: String, val steps: Int)

@Entity(tableName = "walks")
data class WalkRow(
    @PrimaryKey(autoGenerate = true) val id: Long, val startMs: Long, val durationMs: Long,
    val meters: Double, val steps: Int, val fastestKmMs: Long?, val estimated: Boolean,
)

@Dao
interface WalkDao {
    @Insert suspend fun insert(row: WalkRow)
    @Query("SELECT * FROM walks ORDER BY startMs DESC") fun observe(): Flow<List<WalkRow>>
}

fun StepMinuteRow.toSteps() = MinuteSteps(minute, steps, meters)

@Database(entities = [StepMinuteRow::class, WalkRow::class, SensorSpanRow::class, SensorReadingRow::class], version = 1)
abstract class StepDatabase : RoomDatabase() {
    abstract fun steps(): StepDao
    abstract fun walks(): WalkDao

    companion object {
        fun open(context: Context): StepDatabase =
            Room.databaseBuilder(context, StepDatabase::class.java, "steps.db").build()
    }
}
