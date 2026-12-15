package netbrawl.proxy

import java.net.InetSocketAddress

/**
 * Usage: proxy [--listen 40001] [--server 127.0.0.1:40000] [--latency 50] [--jitter 10] [--loss 5] [--seed 1]
 * Latency and jitter are in milliseconds, loss in percent.
 */
fun main(args: Array<String>) {
    val options = parseOptions(args)
    val (host, port) = (options["server"] ?: "127.0.0.1:40000").split(":")
    val config = ProxyConfig(
        latencyMillis = options["latency"]?.toInt() ?: 50,
        jitterMillis = options["jitter"]?.toInt() ?: 10,
        lossPercent = options["loss"]?.toDouble() ?: 5.0,
        seed = options["seed"]?.toLong() ?: 1,
    )
    val proxy = LossyProxy(options["listen"]?.toInt() ?: 40_001, InetSocketAddress(host, port.toInt()), config).start()
    println("Proxy on UDP ${proxy.port} -> $host:$port with $config")
    while (true) {
        Thread.sleep(5_000)
        println("forwarded ${proxy.forwarded.get()}, dropped ${proxy.dropped.get()}")
    }
}

private fun parseOptions(args: Array<String>): Map<String, String> {
    require(args.size % 2 == 0 && args.indices.step(2).all { args[it].startsWith("--") }) {
        "options must be --name value pairs"
    }
    return args.toList().chunked(2).associate { (name, value) -> name.removePrefix("--") to value }
}
