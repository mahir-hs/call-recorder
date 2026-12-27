package dev.opencallrecorder.sync

import java.io.File
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CloudTest {
    private val server = MockWebServer()
    private val file = File.createTempFile("call", ".m4a").apply { writeText("sound") }
    private val seen = mutableListOf<String>()

    @After fun stop() {
        server.shutdown()
        file.delete()
    }

    private fun answer(reply: (RecordedRequest) -> MockResponse) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(seen) { seen += "${request.method} ${request.requestUrl!!.encodedPath}" }
                return reply(request)
            }
        }
    }

    private fun code(code: Int, body: String = "") = MockResponse().setResponseCode(code).setBody(body)

    private fun problem(work: () -> Unit): CloudProblem {
        try {
            work()
        } catch (e: CloudException) {
            return e.problem
        }
        fail("It should have failed")
        throw AssertionError()
    }

    private fun dav() = WebDav(OkHttpClient(), server.url("/dav").toString(), "me", "pw")

    @Test fun webDavMakesTheFolderAgainIfItIsGone() {
        var folder = false
        answer {
            when (it.method) {
                "HEAD" -> code(404)
                "MKCOL" -> code(201).also { folder = true }
                else -> code(if (folder) 201 else 409)
            }
        }
        dav().upload(file, "Rina 1.m4a", 1)
        val path = "/dav/Open%20Call%20Recorder/"
        assertEquals(listOf("HEAD ${path}Rina%201.m4a", "PUT ${path}Rina%201.m4a", "MKCOL $path", "PUT ${path}Rina%201.m4a"), seen)
    }

    @Test fun webDavSkipsWhatIsThere() {
        answer { MockResponse().setHeader("Content-Length", file.length()) }
        dav().upload(file, "a", 1)
        assertEquals(1, seen.size)
    }

    @Test fun webDavExplainsProblems() {
        answer { code(401) }
        assertEquals(CloudProblem.SIGN_IN, problem { dav().connect() })
        answer { code(507) }
        assertEquals(CloudProblem.FULL, problem { dav().upload(file, "a", 1) })
        answer { code(503) }
        assertEquals(CloudProblem.SERVER, problem { dav().connect() })
        answer { code(405) }
        assertTrue(dav().connect().startsWith("me, "))
        val off = dav()
        server.shutdown()
        assertEquals(CloudProblem.OFFLINE, problem { off.connect() })
    }

    @Test fun driveUploadsOnceIntoItsFolder() {
        val stored = mutableListOf<String>()
        var folders = 0
        answer { request ->
            val query = request.requestUrl!!.queryParameter("q").orEmpty()
            assertEquals("Bearer t", request.getHeader("Authorization"))
            when {
                request.method == "GET" && "appProperties" in query -> code(200, if (stored.isEmpty()) """{"files":[]}""" else """{"files":[{"id":"f"}]}""")
                request.method == "GET" -> code(200, """{"files":[]}""")
                request.method == "PUT" -> code(200, "{}").also { stored += request.body.readUtf8() }
                "upload" in request.path!! -> {
                    val body = request.body.readUtf8()
                    assertTrue(body, """"parents":["d"]""" in body && """"recording":"42"""" in body)
                    code(200).setHeader("Location", server.url("/session"))
                }
                else -> code(200, """{"id":"d"}""").also { folders++ }
            }
        }
        val drive = Drive(OkHttpClient(), "t", server.url("/").toString())
        drive.upload(file, "Rina.m4a", 42)
        drive.upload(file, "Rina.m4a", 42)
        assertEquals(listOf("sound"), stored)
        assertEquals(1, folders)
    }

    @Test fun driveExplainsProblems() {
        fun drive() = Drive(OkHttpClient(), "t", server.url("/").toString())
        answer { code(403, """{"error":{"errors":[{"reason":"storageQuotaExceeded"}]}}""") }
        assertEquals(CloudProblem.FULL, problem { drive().upload(file, "a", 1) })
        answer { code(401) }
        assertEquals(CloudProblem.SIGN_IN, problem { drive().connect() })
        answer { code(403, "userRateLimitExceeded") }
        assertEquals(CloudProblem.SERVER, problem { drive().connect() })
    }
}
