package netbrawl.server

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class DashboardTest {
    private val stats = ServerStats(3, 120, 45, 90, 270)

    @Test
    fun `stats endpoint returns the current server stats`() = testApplication {
        application { dashboard { stats } }
        val response = client.get("/api/stats")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(stats, Json.decodeFromString<ServerStats>(response.bodyAsText()))
    }

    @Test
    fun `root serves the polling page`() = testApplication {
        application { dashboard { stats } }
        assertContains(client.get("/").bodyAsText(), "/api/stats")
    }
}
