package netbrawl.server

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty

private const val DEFAULT_GAME_PORT = 40_000
private const val DEFAULT_HTTP_PORT = 8_081

/** Usage: server [--port 40000] [--http-port 8081] */
fun main(args: Array<String>) {
    val options = parseOptions(args)
    val gameServer = GameServer(options["port"]?.toInt() ?: DEFAULT_GAME_PORT).start()
    val httpPort = options["http-port"]?.toInt() ?: DEFAULT_HTTP_PORT
    println("Game server on UDP ${gameServer.port}, dashboard on http://localhost:$httpPort")
    embeddedServer(Netty, port = httpPort) { dashboard { gameServer.stats } }.start(wait = true)
}

private fun parseOptions(args: Array<String>): Map<String, String> {
    require(args.size % 2 == 0 && args.indices.step(2).all { args[it].startsWith("--") }) {
        "options must be --name value pairs"
    }
    return args.toList().chunked(2).associate { (name, value) -> name.removePrefix("--") to value }
}
