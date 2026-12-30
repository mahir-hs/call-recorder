package dev.opencallrecorder.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class NotABackup(detail: String) : IOException(detail)

/** The backup file: a zip with the recordings under readable names, and a list with everything else about them. */
object BackupFile {
    private const val LIST = "recordings.json"
    private const val FORMAT = 1

    /** Returns the recordings that were written. Those deleted meanwhile are left out. */
    fun write(target: OutputStream, recordings: List<Recording>, onStep: (Int) -> Unit = {}): List<Recording> {
        val names = mutableSetOf(LIST)
        val files = recordings.filter { it.file.exists() }.associateWith { recording ->
            recording.fileName.let { if (names.add(it)) it else "${recording.id} $it".also(names::add) }
        }
        val written = mutableListOf<Recording>()
        ZipOutputStream(target.buffered()).use { zip ->
            zip.setLevel(Deflater.NO_COMPRESSION) // The sound is compressed already.
            zip.putNextEntry(ZipEntry(LIST))
            val list = JSONArray(files.map { (recording, name) -> toJson(recording).put("file", name) })
            zip.write(JSONObject().put("format", FORMAT).put("recordings", list).toString().toByteArray())
            zip.closeEntry()
            files.entries.forEachIndexed { i, (recording, name) ->
                // Deleted just now: it stays empty, because a missing one means that the backup was cut off.
                val sound = runCatching { recording.file.inputStream() }.getOrNull()
                zip.putNextEntry(ZipEntry(name))
                sound?.use { it.copyTo(zip) }
                zip.closeEntry()
                if (sound != null) written += recording
                onStep(i + 1)
            }
        }
        return written
    }

    /**
     * Reads a backup. The file may come from anywhere, so nothing in it decides where a file is written: [onRecording]
     * gets the sound and must read it. [onStep] gets how many were read, and how many there are.
     */
    fun read(source: InputStream, onStep: (Int, Int) -> Unit = { _, _ -> }, onRecording: (Recording, InputStream) -> Unit) {
        ZipInputStream(source.buffered()).use { zip ->
            if (zip.nextEntry?.name != LIST) throw NotABackup("No list")
            val waiting = try {
                val list = JSONObject(String(zip.readBytes()))
                if (list.getInt("format") > FORMAT) throw NotABackup("Made by a newer version")
                list.getJSONArray("recordings").let { all -> (0 until all.length()).map(all::getJSONObject) }
                    .associateTo(mutableMapOf()) { it.getString("file") to fromJson(it) }
            } catch (e: org.json.JSONException) {
                throw NotABackup(e.toString())
            }
            val total = waiting.size
            while (true) {
                val entry = zip.nextEntry ?: if (waiting.isEmpty()) break else throw IOException("${waiting.size} recordings are missing")
                val recording = waiting.remove(entry.name) ?: continue
                onRecording(recording, zip)
                onStep(total - waiting.size, total)
            }
        }
    }

    private fun toJson(recording: Recording) = JSONObject()
        .put("id", recording.id)
        .put("length", recording.durationMs)
        .put("number", recording.number)
        .put("name", recording.name)
        .put("caller", recording.caller)
        .put("incoming", recording.incoming)
        .put("app", recording.app)
        .put("voice", recording.voice)
        .put("source", recording.source)
        .put("heard", recording.heard)
        .put("shape", JSONArray(recording.bars))
        .put("note", recording.note)
        .put("starred", recording.starred)
        .put("bookmarks", JSONArray(Bookmark.toJson(recording.bookmarks)))

    private fun fromJson(json: JSONObject): Recording {
        fun text(key: String) = if (json.isNull(key)) null else json.getString(key)
        val id = json.getLong("id")
        val shape = json.getJSONArray("shape")
        return Recording(
            id = id, file = File("$id.m4a"), startedAt = id,
            durationMs = json.getLong("length"),
            number = text("number"),
            name = text("name"),
            incoming = json.getBoolean("incoming"),
            app = text("app"),
            source = json.getInt("source"),
            heard = json.getBoolean("heard"),
            bars = (0 until shape.length()).map { shape.getInt(it).coerceIn(0, 255) },
            note = text("note"),
            starred = json.getBoolean("starred"),
            bookmarks = Bookmark.fromJson(json.getJSONArray("bookmarks").toString()),
            syncedAt = null,
            voice = json.getBoolean("voice"),
            caller = text("caller"),
        )
    }
}

/** Writes and reads backup files the user picks. Goes on while they look at other screens. */
object Backup {
    sealed interface State {
        data object Idle : State
        data class Working(val restoring: Boolean, val done: Int, val total: Int) : State
        data class Saved(val count: Int) : State
        data class Restored(val count: Int, val alreadyHere: Int) : State
        data class Failed(val restoring: Boolean, val wrongFile: Boolean) : State
    }

    private val scope = CoroutineScope(Dispatchers.IO)
    private var work: Job? = null
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    fun save(context: Context, target: Uri) = start(restoring = false) { job ->
        val app = context.applicationContext
        try {
            val all = Store.recordings.filterNotNull().first()
            _state.value = State.Working(false, 0, all.size)
            val written = app.contentResolver.openOutputStream(target, "wt")!!.use { out ->
                BackupFile.write(out, all) { done ->
                    job.ensureActive()
                    _state.value = State.Working(false, done, all.size)
                }
            }
            Store.setBackedUp(written.map { it.id })
            State.Saved(written.size)
        } catch (e: Exception) {
            // Half a backup looks like a whole one.
            runCatching { DocumentsContract.deleteDocument(app.contentResolver, target) }
            throw e
        }
    }

    fun restore(context: Context, source: Uri) = start(restoring = true) { job ->
        val known = Store.recordings.filterNotNull().first().map { it.id }.toSet()
        var added = 0
        var skipped = 0
        try {
            context.applicationContext.contentResolver.openInputStream(source)!!.use { input ->
                BackupFile.read(input, { done, total -> _state.value = State.Working(true, done, total) }) { recording, sound ->
                    job.ensureActive()
                    val file = Store.incomingFile(recording.id)
                    try {
                        if (recording.id !in known) file.outputStream().use { sound.copyTo(it) }
                        if (recording.id !in known && file.length() > 0 && Store.add(recording.copy(backedUpAt = System.currentTimeMillis()), file)) added++ else skipped++
                    } finally {
                        file.delete()
                    }
                }
            }
        } finally {
            Store.refresh()
        }
        State.Restored(added, skipped)
    }

    fun cancel() {
        work?.cancel()
    }

    fun seen() {
        if (_state.value !is State.Working) _state.value = State.Idle
    }

    private fun start(restoring: Boolean, task: suspend (Job) -> State) {
        if (_state.value is State.Working) return
        _state.value = State.Working(restoring, 0, 0)
        work = scope.launch {
            _state.value = try {
                task(coroutineContext[Job]!!)
            } catch (e: CancellationException) {
                State.Idle
            } catch (e: Exception) {
                Log.e("Backup", if (restoring) "Restore failed" else "Backup failed", e)
                State.Failed(restoring, e is NotABackup)
            }
        }
    }
}
