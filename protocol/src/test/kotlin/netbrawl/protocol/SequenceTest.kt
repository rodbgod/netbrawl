package netbrawl.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SequenceTest {
    @Test
    fun `next sequence wraps from 65535 to 0`() {
        assertEquals(0, nextSequence(65_535))
        assertEquals(1, nextSequence(0))
    }

    @Test
    fun `comparison treats wrapped sequences as newer`() {
        assertTrue(sequenceGreaterThan(0, 65_535))
        assertTrue(sequenceGreaterThan(10, 65_530))
        assertFalse(sequenceGreaterThan(65_535, 0))
        assertTrue(sequenceGreaterThan(2, 1))
        assertFalse(sequenceGreaterThan(1, 1))
    }

    @Test
    fun `header stamps count up and wrap`() {
        val acks = Acks()
        val sequences = List(65_538) { acks.nextHeader().sequence }
        assertEquals(listOf(65_534, 65_535, 0, 1), sequences.takeLast(4))
    }

    @Test
    fun `acks every packet received across the wrap`() {
        val acks = Acks()
        listOf(65_534, 65_535, 0, 1).forEach { acks.received(it) }
        val header = acks.nextHeader()
        assertEquals(1, header.ack)
        assertEquals(listOf(1, 0, 65_535, 65_534), header.ackedSequences())
    }

    @Test
    fun `records late packets in the ack bits without moving the latest`() {
        val acks = Acks()
        assertTrue(acks.received(10))
        assertTrue(acks.received(12))
        assertFalse(acks.received(11))
        assertEquals(12, acks.remoteSequence)
        assertEquals(listOf(12, 11, 10), acks.nextHeader().ackedSequences())
    }

    @Test
    fun `leaves gaps for lost packets`() {
        val acks = Acks()
        listOf(1, 2, 4).forEach { acks.received(it) }
        assertEquals(listOf(4, 2, 1), acks.nextHeader().ackedSequences())
    }

    @Test
    fun `forgets history after a jump larger than the ack window`() {
        val acks = Acks()
        acks.received(100)
        acks.received(200)
        assertEquals(listOf(200), acks.nextHeader().ackedSequences())
    }

    @Test
    fun `keeps the previous packet at the edge of the window`() {
        val acks = Acks()
        acks.received(100)
        acks.received(132)
        assertEquals(listOf(132, 100), acks.nextHeader().ackedSequences())
    }
}
