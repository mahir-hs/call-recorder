package dev.opencallrecorder.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Copies of recordings in a folder that other apps can see, and that stays when the app is uninstalled. */
object PhoneFolder {
    /** Before Android 10 this would need access to all files. */
    val available = Build.VERSION.SDK_INT >= 29

    /** Android 12 added a folder meant for recordings. */
    val path = (if (Build.VERSION.SDK_INT >= 31) "Recordings" else "Music") + "/Open Call Recorder"

    fun fileName(title: String, startedAt: Long, pattern: String = "yyyy-MM-dd HH-mm"): String {
        val time = SimpleDateFormat(pattern, Locale.US).format(Date(startedAt))
        return "${title.replace(Regex("""[\\/:*?"<>|]"""), "_")} $time.m4a"
    }

    @RequiresApi(29)
    fun copy(context: Context, file: File, title: String, startedAt: Long) {
        val resolver = context.contentResolver
        val target = resolver.insert(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName(title, startedAt))
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, path)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            },
        ) ?: error("No place for the copy")
        try {
            resolver.openOutputStream(target)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(target, null, null)
            throw e
        }
    }
}
