package netbrawl.protocol

private const val SEQUENCE_MASK = 0xFFFF
private const val HALF_RANGE = 32_768
private const val ACK_WINDOW = 32

fun nextSequence(sequence: Int): Int = (sequence + 1) and SEQUENCE_MASK

/** True when [a] is newer than [b] on the 16-bit sequence circle, so 0 counts as newer than 65535. */
fun sequenceGreaterThan(a: Int, b: Int): Boolean =
    (a > b && a - b <= HALF_RANGE) || (a < b && b - a > HALF_RANGE)

/** How far [newer] is ahead of [older], accounting for wraparound. */
fun sequenceDistance(newer: Int, older: Int): Int = (newer - older) and SEQUENCE_MASK

/** Every sequence this header acknowledges: [Header.ack] plus each set bit, bit n meaning ack - 1 - n. */
fun Header.ackedSequences(): List<Int> =
    listOf(ack) + (0 until ACK_WINDOW).filter { ackBits and (1 shl it) != 0 }.map { (ack - 1 - it) and SEQUENCE_MASK }

/**
 * Sequence and ack bookkeeping for one side of a connection. Stamp outgoing packets with
 * [nextHeader] and report every valid incoming packet with [received].
 */
class Acks {
    private var localSequence = 0
    var remoteSequence = 0
        private set
    var ackBits = 0
        private set
    private var receivedAny = false

    fun nextHeader(): Header = Header(localSequence, remoteSequence, ackBits).also {
        localSequence = nextSequence(localSequence)
    }

    /** Returns true when [sequence] is the newest seen so far. */
    fun received(sequence: Int): Boolean {
        if (!receivedAny) {
            receivedAny = true
            remoteSequence = sequence
            return true
        }
        if (sequenceGreaterThan(sequence, remoteSequence)) {
            val shift = sequenceDistance(sequence, remoteSequence)
            val shifted = if (shift >= ACK_WINDOW) 0 else ackBits shl shift
            val previousBit = if (shift <= ACK_WINDOW) 1 shl (shift - 1) else 0
            ackBits = shifted or previousBit
            remoteSequence = sequence
            return true
        }
        val behind = sequenceDistance(remoteSequence, sequence)
        if (behind in 1..ACK_WINDOW) ackBits = ackBits or (1 shl (behind - 1))
        return false
    }
}
