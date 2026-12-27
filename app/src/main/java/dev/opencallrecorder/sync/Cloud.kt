package dev.opencallrecorder.sync

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

/** Why an upload failed, and so whether waiting helps. */
enum class CloudProblem(val passes: Boolean) { OFFLINE(true), SERVER(true), SIGN_IN(false), FULL(false), FOLDER(false) }

class CloudException(val problem: CloudProblem, detail: String) : IOException("$problem: $detail")

/** A place that recordings can be copied to. Every call blocks. */
interface Cloud {
    /** Checks that uploading will work. Returns the account's name to show. */
    fun connect(): String

    /** [id] tells recordings apart, so that one whose upload was cut off is not stored twice. */
    fun upload(file: File, name: String, id: Long)

    companion object {
        const val FOLDER = "Open Call Recorder"

        val http: OkHttpClient by lazy {
            OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()
        }
    }
}

private val sound = "audio/mp4".toMediaType()

private fun OkHttpClient.send(request: Request): Response = try {
    newCall(request).execute()
} catch (e: IOException) {
    throw CloudException(CloudProblem.OFFLINE, e.toString())
}

/** Nextcloud, ownCloud, Synology and other servers that speak WebDAV. */
class WebDav(private val http: OkHttpClient, address: String, private val user: String, password: String) : Cloud {
    private val base = address.trimEnd('/').plus("/").toHttpUrl()
    private val folder = base.newBuilder().addPathSegment(Cloud.FOLDER).addPathSegment("").build()
    private val login = Credentials.basic(user, password, Charsets.UTF_8)

    override fun connect(): String {
        makeFolder()
        return "$user, ${base.host}"
    }

    override fun upload(file: File, name: String, id: Long) {
        val target = folder.newBuilder().addPathSegment(name).build()
        val size = send(target, "HEAD").use { if (it.isSuccessful) it.header("Content-Length")?.toLongOrNull() else null }
        if (size == file.length()) return
        val sent = send(target, "PUT", file.asRequestBody(sound)).use { it.code }
        if (sent != 404 && sent != 409) return check(sent)
        makeFolder() // Someone deleted it.
        check(send(target, "PUT", file.asRequestBody(sound)).use { it.code })
    }

    private fun makeFolder() {
        val code = send(folder, "MKCOL").use { it.code }
        if (code != 405) check(code) // 405 means that it exists.
    }

    private fun send(url: HttpUrl, method: String, body: RequestBody? = null) =
        http.send(Request.Builder().url(url).header("Authorization", login).method(method, body).build())

    private fun check(code: Int) = when (code) {
        in 200..299 -> Unit
        401, 403 -> throw CloudException(CloudProblem.SIGN_IN, "HTTP $code")
        507, 413 -> throw CloudException(CloudProblem.FULL, "HTTP $code")
        in 300..499 -> throw CloudException(CloudProblem.FOLDER, "HTTP $code")
        else -> throw CloudException(CloudProblem.SERVER, "HTTP $code")
    }
}

/** Google Drive, with access to nothing but the files this app made. */
class Drive(private val http: OkHttpClient, private val token: String, api: String = "https://www.googleapis.com") : Cloud {
    private val api = api.toHttpUrl()
    private var folder: String? = null

    override fun connect(): String =
        json(get("drive/v3/about") { addQueryParameter("fields", "user(emailAddress)") }).getJSONObject("user").getString("emailAddress")

    override fun upload(file: File, name: String, id: Long) {
        if (find("appProperties has { key='recording' and value='$id' }") != null) return
        val details = JSONObject()
            .put("name", name)
            .put("parents", JSONArray(listOf(folder())))
            .put("appProperties", JSONObject().put("recording", id.toString()))
        val start = request("upload/drive/v3/files") { addQueryParameter("uploadType", "resumable") }
            .header("X-Upload-Content-Type", "audio/mp4")
            .header("X-Upload-Content-Length", file.length().toString())
            .post(details.body())
        val session = http.send(start.build()).use {
            check(it)
            it.header("Location") ?: throw CloudException(CloudProblem.SERVER, "No upload address")
        }
        http.send(Request.Builder().url(session).header("Authorization", "Bearer $token").put(file.asRequestBody(sound)).build()).use(::check)
    }

    private fun folder(): String = folder ?: run {
        val kind = "application/vnd.google-apps.folder"
        find("mimeType='$kind' and name='${Cloud.FOLDER}'")
            ?: json(request("drive/v3/files").post(JSONObject().put("name", Cloud.FOLDER).put("mimeType", kind).body())).getString("id")
    }.also { folder = it }

    private fun find(query: String): String? {
        val files = json(get("drive/v3/files") {
            addQueryParameter("q", "$query and trashed=false")
            addQueryParameter("fields", "files(id)")
        }).getJSONArray("files")
        return if (files.length() == 0) null else files.getJSONObject(0).getString("id")
    }

    private fun get(path: String, query: HttpUrl.Builder.() -> Unit) = request(path, query).get()

    private fun request(path: String, query: HttpUrl.Builder.() -> Unit = {}) = Request.Builder()
        .url(api.newBuilder().addPathSegments(path).apply(query).build())
        .header("Authorization", "Bearer $token")

    private fun JSONObject.body() = toString().toRequestBody("application/json; charset=utf-8".toMediaType())

    private fun json(request: Request.Builder): JSONObject = http.send(request.build()).use {
        check(it)
        try {
            JSONObject(it.body!!.string())
        } catch (e: IOException) {
            throw CloudException(CloudProblem.OFFLINE, e.toString())
        }
    }

    private fun check(response: Response) {
        if (response.isSuccessful) return
        val text = runCatching { response.body?.string() }.getOrNull().orEmpty()
        val problem = when {
            "storageQuotaExceeded" in text -> CloudProblem.FULL
            response.code == 401 -> CloudProblem.SIGN_IN
            response.code == 429 || "ateLimitExceeded" in text || response.code >= 500 -> CloudProblem.SERVER
            else -> CloudProblem.SIGN_IN
        }
        throw CloudException(problem, "HTTP ${response.code} ${text.take(300)}")
    }
}
