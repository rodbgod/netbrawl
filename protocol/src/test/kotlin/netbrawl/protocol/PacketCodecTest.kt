package netbrawl.protocol

import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PacketCodecTest {
    private val header = Header(sequence = 65_535, ack = 12_345, ackBits = 0x8000_0001.toInt())

    private fun roundTrip(packet: Packet): Packet? = PacketCodec.decode(PacketCodec.encode(packet))

    @Test
    fun `round trips connect`() {
        val packet = Packet(header, Connect)
        assertEquals(packet, roundTrip(packet))
    }

    @Test
    fun `round trips input`() {
        val packet = Packet(header, Input(moveX = -1, moveY = 1))
        assertEquals(packet, roundTrip(packet))
    }

    @Test
    fun `round trips an empty snapshot`() {
        val packet = Packet(header, Snapshot(tick = 0, players = emptyList()))
        assertEquals(packet, roundTrip(packet))
    }

    @Test
    fun `round trips a full snapshot`() {
        val players = List(MAX_PLAYERS) { PlayerState(id = it + 1, x = it * 1.5f, y = -it.toFloat()) }
        val packet = Packet(header, Snapshot(tick = Int.MAX_VALUE, players = players))
        assertEquals(packet, roundTrip(packet))
    }

    @Test
    fun `encodes the header in a fixed size`() {
        assertEquals(PacketCodec.HEADER_SIZE, PacketCodec.encode(Packet(header, Connect)).remaining())
    }

    @Test
    fun `rejects a foreign protocol id`() {
        val bytes = PacketCodec.encode(Packet(header, Connect))
        bytes.putInt(0, 0x12345678)
        assertNull(PacketCodec.decode(bytes))
    }

    @Test
    fun `rejects truncated packets`() {
        val bytes = PacketCodec.encode(Packet(header, Snapshot(1, listOf(PlayerState(1, 2f, 3f)))))
        bytes.limit(bytes.limit() - 1)
        assertNull(PacketCodec.decode(bytes))
    }

    @Test
    fun `rejects unknown message types and out of range input`() {
        val unknownType = PacketCodec.encode(Packet(header, Connect)).put(PacketCodec.HEADER_SIZE - 1, 99)
        assertNull(PacketCodec.decode(unknownType))
        val badInput = PacketCodec.encode(Packet(header, Input(0, 0))).put(PacketCodec.HEADER_SIZE, 5)
        assertNull(PacketCodec.decode(badInput))
    }

    @Test
    fun `rejects garbage`() {
        assertNull(PacketCodec.decode(ByteBuffer.wrap(byteArrayOf(1, 2, 3))))
    }
}
