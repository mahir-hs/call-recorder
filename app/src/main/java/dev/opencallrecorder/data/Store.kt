package dev.opencallrecorder.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Build
import android.util.Log
import dev.opencallrecorder.CallTracker
import dev.opencallrecorder.audio.CallRecorder
import dev.opencallrecorder.audio.M4a
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Recording(
    val id: Long,
    val file: File,
    val startedAt: Long,
    val durationMs: Long,
    val number: String?,
    val name: String?,
    val incoming: Boolean,
    /** The app of an internet call, empty if unknown. Null for a SIM call. */
    val app: String?,
    val source: Int,
    /** False when Android only gave us silence. */
    val heard: Boolean,
    /** The user's answer to "can you hear both voices?", or null if not answered. */
    val bothVoices: Boolean?,
    val bars: List<Int>,
)

/** Recordings and their details. Everything lives in the app's private storage. */
object Store {
    private const val TAG = "Store"

    /** All database and file work happens here, in order. */
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var app: Context
    private lateinit var db: SQLiteDatabase

    private val _recordings = MutableStateFlow<List<Recording>?>(null)

    /** Finished recordings, newest first. Null until first loaded. */
    val recordings: StateFlow<List<Recording>?> = _recordings

    private val folder get() = File(app.filesDir, "recordings").apply { mkdirs() }

    fun init(context: Context) {
        app = context.applicationContext
        run {
            db = Helper(app).writableDatabase
            recoverUnfinished()
            reload()
        }
    }

    /** The raw file for a call that is starting. A leftover one after a crash is recovered at next launch. */
    fun rawFile(startedAt: Long) = File(folder, "$startedAt.aac")

    fun begin(startedAt: Long, call: CallTracker.Call) = run {
        db.insertOrThrow("recordings", null, ContentValues().apply {
            put("started_at", startedAt)
            put("incoming", call.incoming)
            put("number", call.number)
            put("app", call.app)
            put("name", call.name)
        })
    }

    /** Android often reports the number a moment after the call starts. */
    fun setNumber(startedAt: Long, number: String) = run {
        db.update("recordings", ContentValues().apply { put("number", number) }, "started_at = ?", arrayOf(startedAt.toString()))
    }

    fun setAppCall(startedAt: Long, app: String?, name: String?) = run {
        val values = ContentValues().apply {
            put("app", app)
            put("name", name)
        }
        db.update("recordings", values, "started_at = ?", arrayOf(startedAt.toString()))
    }

    fun finish(startedAt: Long, result: CallRecorder.Result, onSaved: (Boolean) -> Unit) = run {
        val saved = save(startedAt, ContentValues().apply {
            put("source", result.source)
            put("heard", result.heard)
            put("bars", result.bars)
        })
        reload()
        onSaved(saved)
    }

    fun answerBothVoices(recording: Recording, heardBoth: Boolean) = run {
        val values = ContentValues().apply { put("both_voices", heardBoth) }
        db.update("recordings", values, "started_at = ?", arrayOf(recording.id.toString()))
        reload()
    }

    fun delete(recording: Recording) = run {
        recording.file.delete()
        db.delete("recordings", "started_at = ?", arrayOf(recording.id.toString()))
        reload()
    }

    private fun recoverUnfinished() {
        val unfinished = db.rawQuery("SELECT started_at FROM recordings WHERE duration_ms IS NULL", null)
            .use { c -> c.map { it.getLong(0) } }
        for (startedAt in unfinished) save(startedAt, ContentValues())
    }

    /** Converts the raw file and completes its row. Returns false, removing the row, if there was no audio. */
    private fun save(startedAt: Long, values: ContentValues): Boolean {
        val raw = rawFile(startedAt)
        val target = File(folder, "$startedAt.m4a")
        val key = arrayOf(startedAt.toString())
        val duration = when {
            raw.exists() -> try {
                M4a.fromAdts(raw, target)
            } catch (e: Exception) {
                // Often a full disk. Keep the raw file and its row, so that the next launch tries again.
                Log.e(TAG, "Could not convert $raw", e)
                target.delete()
                return false
            }
            else -> 0
        }
        if (duration == 0L) {
            raw.delete()
            target.delete()
            db.delete("recordings", "started_at = ?", key)
            return false
        }
        values.put("duration_ms", duration)
        val appCall = db.rawQuery("SELECT 1 FROM recordings WHERE started_at = ? AND app IS NOT NULL", key).use { it.count > 0 }
        if (!appCall) {
            val number = number(startedAt)
            values.put("number", number)
            values.put("name", number?.let { CallInfo.contactName(app, it) })
        }
        db.update("recordings", values, "started_at = ?", key)
        raw.delete()
        copyToFolder(startedAt, target)
        return true
    }

    /** The recording itself is already safe, so a failed copy is only logged. */
    private fun copyToFolder(startedAt: Long, file: File) {
        if (Build.VERSION.SDK_INT < 29 || !Prefs.folderCopy) return
        val title = db.rawQuery("SELECT name, number, app FROM recordings WHERE started_at = ?", arrayOf(startedAt.toString()))
            .use { c -> c.map { row -> (0..2).firstNotNullOfOrNull { row.getString(it)?.takeIf(String::isNotBlank) } } }.firstOrNull()
        try {
            PhoneFolder.copy(app, file, title ?: "Call", startedAt)
        } catch (e: Exception) {
            Log.e(TAG, "Could not copy to the phone's folder", e)
        }
    }

    private fun number(startedAt: Long): String? {
        val (known, incoming) = db.rawQuery(
            "SELECT number, incoming FROM recordings WHERE started_at = ?", arrayOf(startedAt.toString()),
        ).use { c -> c.map { it.getString(0) to (it.getInt(1) == 1) } }.firstOrNull() ?: return null
        if (known != null) return known
        val previousStart = db.rawQuery(
            "SELECT MAX(started_at) FROM recordings WHERE started_at < ?", arrayOf(startedAt.toString()),
        ).use { c -> c.map { it.getLong(0) } }.first()
        return CallInfo.numberFromCallLog(app, startedAt, incoming, previousStart)
    }

    private fun reload() {
        _recordings.value = db.rawQuery(
            "SELECT started_at, duration_ms, number, name, incoming, source, heard, both_voices, bars, app " +
                "FROM recordings WHERE duration_ms IS NOT NULL ORDER BY started_at DESC",
            null,
        ).use { cursor ->
            cursor.map {
                Recording(
                    id = it.getLong(0),
                    file = File(folder, "${it.getLong(0)}.m4a"),
                    startedAt = it.getLong(0),
                    durationMs = it.getLong(1),
                    number = it.getString(2),
                    name = it.getString(3),
                    incoming = it.getInt(4) == 1,
                    source = it.getInt(5),
                    heard = it.getInt(6) == 1,
                    bothVoices = if (it.isNull(7)) null else it.getInt(7) == 1,
                    bars = it.getBlob(8)?.map { b -> b.toInt() and 0xFF }.orEmpty(),
                    app = it.getString(9),
                )
            }
        }
    }

    private fun <T> Cursor.map(read: (Cursor) -> T): List<T> = buildList { while (moveToNext()) add(read(this@map)) }

    private fun run(work: () -> Unit) {
        worker.execute {
            try {
                work()
            } catch (e: Exception) {
                Log.e(TAG, "Storage work failed", e)
            }
        }
    }

    private class Helper(context: Context) : SQLiteOpenHelper(context, "recordings.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) = db.execSQL(
            """CREATE TABLE recordings (
                started_at INTEGER PRIMARY KEY,
                duration_ms INTEGER,
                number TEXT,
                name TEXT,
                incoming INTEGER NOT NULL,
                source INTEGER NOT NULL DEFAULT -1,
                heard INTEGER NOT NULL DEFAULT 1,
                both_voices INTEGER,
                bars BLOB,
                app TEXT
            )""",
        )

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
            db.execSQL("ALTER TABLE recordings ADD COLUMN app TEXT")
    }
}
