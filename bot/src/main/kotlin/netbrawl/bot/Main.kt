package netbrawl.bot

import netbrawl.protocol.TICK_RATE_HZ
import java.net.InetSocketAddress
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.LockSupport

private val TICK_NANOS = TimeUnit.SECONDS.toNanos(1) / TICK_RATE_HZ
private val REPORT_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(1)

/** Usage: bot [--server 127.0.0.1:40000] [--count 1] [--seconds 0 (run forever)] [--seed 1] */
fun main(args: Array<String>) {
    val options = parseOptions(args)
    val (host, port) = (options["server"] ?: "127.0.0.1:40000").split(":")
    val server = InetSocketAddress(host, port.toInt())
    val count = options["count"]?.toInt() ?: 1
    val seconds = options["seconds"]?.toLong() ?: 0
    val seed = options["seed"]?.toLong() ?: 1

    val bots = List(count) { Bot(server, seed + it) }
    val deadline = if (seconds > 0) System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds) else Long.MAX_VALUE
    var nextReport = System.nanoTime() + REPORT_INTERVAL_NANOS
    runAtTickRate(until = deadline) { now ->
        bots.forEach { it.tick(now) }
        if (now >= nextReport) {
            println(report(bots))
            nextReport += REPORT_INTERVAL_NANOS
        }
    }
    bots.forEach(Bot::close)
}

/** Calls [tick] at the server tick rate until [until] (a System.nanoTime value) passes. */
fun runAtTickRate(until: Long, tick: (Long) -> Unit) {
    var next = System.nanoTime()
    while (next < until) {
        tick(System.nanoTime())
        next += TICK_NANOS
        LockSupport.parkNanos(next - System.nanoTime())
    }
}

private fun report(bots: List<Bot>): String {
    val rtts = bots.mapNotNull { it.rttMillis }
    val averageRtt = if (rtts.isEmpty()) "-" else "%.1f ms".format(Locale.ROOT, rtts.average())
    return "bots connected ${bots.count { it.connected }}/${bots.size}, " +
        "snapshots ${bots.sumOf { it.snapshotsReceived }}, average rtt $averageRtt"
}

private fun parseOptions(args: Array<String>): Map<String, String> {
    require(args.size % 2 == 0 && args.indices.step(2).all { args[it].startsWith("--") }) {
        "options must be --name value pairs"
    }
    return args.toList().chunked(2).associate { (name, value) -> name.removePrefix("--") to value }
}
