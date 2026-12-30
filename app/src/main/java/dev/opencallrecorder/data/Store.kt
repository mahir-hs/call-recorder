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
import dev.opencallrecorder.audio.Levels
import dev.opencallrecorder.audio.M4a
import dev.opencallrecorder.sync.Sync
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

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
    val bars: List<Int>,
    val note: String?,
    val starred: Boolean,
    val bookmarks: List<Bookmark>,
    /** When it was copied to the cloud, or null. */
    val syncedAt: Long?,
    /** Recorded with the Record button, so it is not a call. */
    val voice: Boolean = false,
    /** Who the call was with, whatever the user named the recording. */
    val caller: String? = name,
    /** When it was last written to a backup file, or null. */
    val backedUpAt: Long? = null,
)

/** A moment in a call that the user marked. */
data class Bookmark(val atMs: Int, val text: String) {
    companion object {
        fun toJson(all: List<Bookmark>): String =
            JSONArray(all.sortedBy { it.atMs }.map { JSONObject().put("at", it.atMs).put("text", it.text) }).toString()

        fun fromJson(text: String): List<Bookmark> {
            val all = JSONArray(text)
            return (0 until all.length()).map(all::getJSONObject).map { Bookmark(it.getInt("at"), it.getString("text")) }
        }
    }
}

/** Recordings and their details. Everything lives in the app's private storage. */
object Store {
    private const val TAG = "Store"

    /** All database and file work happens here, in order. */
    private val worker = Executors.newSingleThreadExecutor()
    /** Prepares the detailed waveform, so that it is ready when the recording is opened. */
    private val measurer = Executors.newSingleThreadExecutor()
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

    fun beginVoice(startedAt: Long) = run {
        db.insertOrThrow("recordings", null, ContentValues().apply {
            put("started_at", startedAt)
            put("incoming", false)
            put("voice", true)
        })
    }

    /** For a recording that is still under way. */
    fun setLiveBookmarks(startedAt: Long, bookmarks: List<Bookmark>) = run {
        db.update("recordings", ContentValues().apply { put("bookmarks", Bookmark.toJson(bookmarks)) }, "started_at = ?", arrayOf(startedAt.toString()))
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
        if (saved) {
            Sync.recordingSaved(app)
            measurer.execute { runCatching { Levels.load(File(folder, "$startedAt.m4a")) } }
        }
    }

    /** Gives a recording the user's own name. A blank one brings back the name of the caller. */
    fun rename(recording: Recording, name: String) = change(recording) { put("label", name.trim().ifEmpty { null }) }

    fun setNote(recording: Recording, note: String) = change(recording) { put("note", note.trim().ifEmpty { null }) }

    fun setStarred(recording: Recording, starred: Boolean) = change(recording) { put("starred", starred) }

    fun setBookmarks(recording: Recording, bookmarks: List<Bookmark>) =
        change(recording) { put("bookmarks", Bookmark.toJson(bookmarks)) }

    fun setSynced(recording: Recording) = change(recording) { put("synced_at", System.currentTimeMillis()) }

    fun setBackedUp(ids: Collection<Long>) = run {
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            ids.forEach { db.execSQL("UPDATE recordings SET backed_up_at = ? WHERE started_at = ?", arrayOf(now, it)) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        reload()
    }

    /** An empty file to restore a recording into, before [add]. */
    fun incomingFile(id: Long) = File(folder, "$id.part")

    /**
     * Adds a restored recording whose sound is in [sound]. Blocks. Returns false if it is already here.
     * Call [refresh] after the last one.
     */
    fun add(recording: Recording, sound: File): Boolean = worker.submit<Boolean> {
        val target = File(folder, "${recording.id}.m4a")
        val row = ContentValues().apply {
            put("started_at", recording.id)
            put("duration_ms", recording.durationMs)
            put("number", recording.number)
            put("name", recording.caller)
            put("label", recording.name.takeIf { it != recording.caller })
            put("incoming", recording.incoming)
            put("source", recording.source)
            put("heard", recording.heard)
            put("bars", ByteArray(recording.bars.size) { recording.bars[it].toByte() })
            put("app", recording.app)
            put("note", recording.note)
            put("starred", recording.starred)
            put("bookmarks", Bookmark.toJson(recording.bookmarks))
            put("voice", recording.voice)
            put("backed_up_at", recording.backedUpAt)
        }
        db.beginTransaction()
        try {
            val added = !target.exists() && db.insertWithOnConflict("recordings", null, row, SQLiteDatabase.CONFLICT_IGNORE) != -1L
            if (added) {
                if (!sound.renameTo(target)) throw IOException("Could not keep $target")
                db.setTransactionSuccessful()
            }
            added
        } finally {
            db.endTransaction()
        }
    }.get()

    fun refresh() = run(::reload)

    /** For a new cloud, which has none of the recordings yet. */
    fun forgetSynced() = run {
        db.execSQL("UPDATE recordings SET synced_at = NULL")
        reload()
    }

    private fun change(recording: Recording, values: ContentValues.() -> Unit) = run {
        db.update("recordings", ContentValues().apply(values), "started_at = ?", arrayOf(recording.id.toString()))
        reload()
    }

    fun delete(recording: Recording) = run {
        recording.file.delete()
        Levels.fileFor(recording.file).delete()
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
        val simCall = db.rawQuery("SELECT 1 FROM recordings WHERE started_at = ? AND app IS NULL AND voice = 0", key).use { it.count > 0 }
        if (simCall) {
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
        val voice = db.rawQuery("SELECT 1 FROM recordings WHERE started_at = ? AND voice = 1", arrayOf(startedAt.toString())).use { it.count > 0 }
        val title = db.rawQuery("SELECT name, number, app FROM recordings WHERE started_at = ?", arrayOf(startedAt.toString()))
            .use { c -> c.map { row -> (0..2).firstNotNullOfOrNull { row.getString(it)?.takeIf(String::isNotBlank) } } }.firstOrNull()
        try {
            PhoneFolder.copy(app, file, title ?: if (voice) "Voice recording" else "Call", startedAt)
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
            "SELECT started_at, duration_ms, number, COALESCE(label, name), incoming, source, heard, both_voices, bars, app, " +
                "note, starred, bookmarks, synced_at, voice, name, backed_up_at " +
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
                    bars = it.getBlob(8)?.map { b -> b.toInt() and 0xFF }.orEmpty(),
                    app = it.getString(9),
                    note = it.getString(10),
                    starred = it.getInt(11) == 1,
                    bookmarks = it.getString(12)?.let(Bookmark::fromJson).orEmpty(),
                    syncedAt = if (it.isNull(13)) null else it.getLong(13),
                    voice = it.getInt(14) == 1,
                    caller = it.getString(15),
                    backedUpAt = if (it.isNull(16)) null else it.getLong(16),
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

    private class Helper(context: Context) : SQLiteOpenHelper(context, "recordings.db", null, 4) {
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
                app TEXT,
                label TEXT,
                note TEXT,
                starred INTEGER NOT NULL DEFAULT 0,
                bookmarks TEXT,
                synced_at INTEGER,
                voice INTEGER NOT NULL DEFAULT 0,
                backed_up_at INTEGER
            )""",
        )

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            val added = buildList {
                if (oldVersion < 2) add("app TEXT")
                if (oldVersion < 3) addAll(listOf("label TEXT", "note TEXT", "starred INTEGER NOT NULL DEFAULT 0", "bookmarks TEXT", "synced_at INTEGER"))
                if (oldVersion < 4) addAll(listOf("voice INTEGER NOT NULL DEFAULT 0", "backed_up_at INTEGER"))
            }
            added.forEach { db.execSQL("ALTER TABLE recordings ADD COLUMN $it") }
        }
    }
}
