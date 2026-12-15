# Netbrawl

An authoritative UDP game server for a 2D arena brawler.

## Current state

This repo is the foundation:

- **protocol**: packet header (protocol id, 16-bit sequence, ack, 32 ack bits) and `Connect`, `Input` and `Snapshot` messages. Fixed-size `ByteBuffer` encoding, no bit packing or delta compression. Includes wraparound-safe sequence math and ack tracking.
- **server**: fixed 30 Hz loop on a raw `DatagramChannel`. Players move from their latest input in a 1000x1000 arena. Every client gets a full snapshot each tick, and clients silent for 5 seconds are dropped. A Ktor dashboard runs on a separate HTTP port.
- **bot**: headless clients that connect, send random movement every tick, and track snapshots, the last ack and a smoothed RTT.
- **proxy**: UDP relay that adds fixed latency, random jitter and uniform random loss, all from a seed.

## Requirements

- JDK 21
- Gradle 8 installed as `gradle`. Do not rely on `./gradlew`: it downloads Gradle from the internet. All plugins and dependencies resolve from `mavenCentral()` only.

## Build and test

```sh
gradle build
gradle test
```

`gradle test` includes an in-process run of the server, the proxy at 10% loss and 5 bots for about 3 seconds.

## Run

Build launch scripts once:

```sh
gradle installDist
```

Then, in separate terminals:

```sh
# UDP game port 40000, dashboard at http://localhost:8081
server/build/install/server/bin/server --port 40000 --http-port 8081

# listens on 40001; latency and jitter in ms, loss in percent
proxy/build/install/proxy/bin/proxy --listen 40001 --server 127.0.0.1:40000 --latency 50 --jitter 10 --loss 5 --seed 1

# 10 bots through the proxy; --seconds 0 runs until stopped
bot/build/install/bot/bin/bot --server 127.0.0.1:40001 --count 10 --seconds 0 --seed 1
```

`gradle :server:run`, `gradle :proxy:run` and `gradle :bot:run` also work, with options passed as `--args="--count 10"`.

Dashboard API: `GET /api/stats` returns `connectedClients`, `tick`, `averageTickMicros`, `packetsInPerSecond` and `packetsOutPerSecond`. `GET /` serves a page that polls it every second.

## Folder structure

```
protocol/   packet format, codec, sequence and ack tracking
server/     30 Hz UDP game loop, client tracking, Ktor stats dashboard
bot/        headless bot client and multi-bot CLI; end-to-end test
proxy/      seeded latency, jitter and loss proxy
gradle/     version catalog and wrapper
```

## License

MIT. See [LICENSE](LICENSE).
