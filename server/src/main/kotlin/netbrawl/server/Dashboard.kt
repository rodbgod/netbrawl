package netbrawl.server

import io.ktor.http.ContentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

private val DASHBOARD_HTML = checkNotNull(object {}.javaClass.getResource("/dashboard.html")).readText()

fun Application.dashboard(stats: () -> ServerStats) {
    install(ContentNegotiation) { json() }
    routing {
        get("/") { call.respondText(DASHBOARD_HTML, ContentType.Text.Html) }
        get("/api/stats") { call.respond(stats()) }
    }
}
