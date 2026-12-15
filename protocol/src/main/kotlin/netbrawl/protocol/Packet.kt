package netbrawl.protocol

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/** "NBRW". Packets with any other id are ignored, which filters stray traffic on the port. */
const val PROTOCOL_ID = 0x4E425257
const val TICK_RATE_HZ = 30
const val MAX_PLAYERS = 64

data class Header(val sequence: Int, val ack: Int, val ackBits: Int)

sealed interface Message

/** Client asks to join. Resent every tick until the first snapshot arrives. */
data object Connect : Message

/** Movement direction on each axis, each -1, 0 or 1. */
data class Input(val moveX: Int, val moveY: Int) : Message {
    init {
        require(moveX in -1..1 && moveY in -1..1) { "move axes must be -1, 0 or 1" }
    }
}

data class PlayerState(val id: Int, val x: Float, val y: Float)

data class Snapshot(val tick: Int, val players: List<PlayerState>) : Message {
    init {
        require(players.size <= MAX_PLAYERS) { "at most $MAX_PLAYERS players per snapshot" }
    }
}

data class Packet(val header: Header, val message: Message)

/**
 * Fixed-size big-endian layout, no bit packing:
 * header = protocol id (4) + sequence (2) + ack (2) + ack bits (4) + message type (1).
 */
object PacketCodec {
    const val HEADER_SIZE = 13
    private const val PLAYER_SIZE = 12
    const val MAX_PACKET_SIZE = HEADER_SIZE + Int.SIZE_BYTES + Short.SIZE_BYTES + MAX_PLAYERS * PLAYER_SIZE

    private const val TYPE_CONNECT: Byte = 1
    private const val TYPE_INPUT: Byte = 2
    private const val TYPE_SNAPSHOT: Byte = 3

    /** Writes [packet] into [buffer] from its current position. Flip the buffer before sending. */
    fun encode(packet: Packet, buffer: ByteBuffer) {
        buffer.putInt(PROTOCOL_ID)
        buffer.putShort(packet.header.sequence.toShort())
        buffer.putShort(packet.header.ack.toShort())
        buffer.putInt(packet.header.ackBits)
        when (val message = packet.message) {
            Connect -> buffer.put(TYPE_CONNECT)
            is Input -> buffer.put(TYPE_INPUT).put(message.moveX.toByte()).put(message.moveY.toByte())
            is Snapshot -> {
                buffer.put(TYPE_SNAPSHOT).putInt(message.tick).putShort(message.players.size.toShort())
                for (player in message.players) buffer.putInt(player.id).putFloat(player.x).putFloat(player.y)
            }
        }
    }

    fun encode(packet: Packet): ByteBuffer = ByteBuffer.allocate(MAX_PACKET_SIZE).also { encode(packet, it) }.flip()

    /** Returns null for anything malformed: wrong protocol id, unknown type, bad values or truncation. */
    fun decode(buffer: ByteBuffer): Packet? = try {
        if (buffer.getInt() != PROTOCOL_ID) {
            null
        } else {
            val header = Header(
                sequence = buffer.getShort().toInt() and 0xFFFF,
                ack = buffer.getShort().toInt() and 0xFFFF,
                ackBits = buffer.getInt(),
            )
            decodeMessage(buffer)?.let { Packet(header, it) }
        }
    } catch (_: BufferUnderflowException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun decodeMessage(buffer: ByteBuffer): Message? = when (buffer.get()) {
        TYPE_CONNECT -> Connect
        TYPE_INPUT -> Input(buffer.get().toInt(), buffer.get().toInt())
        TYPE_SNAPSHOT -> {
            val tick = buffer.getInt()
            val count = buffer.getShort().toInt()
            require(count in 0..MAX_PLAYERS)
            Snapshot(tick, List(count) { PlayerState(buffer.getInt(), buffer.getFloat(), buffer.getFloat()) })
        }
        else -> null
    }
}
