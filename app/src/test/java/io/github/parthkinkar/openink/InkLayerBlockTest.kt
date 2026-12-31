package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.audio.InkDateBlock
import io.github.parthkinkar.openink.audio.InkMark
import io.github.parthkinkar.openink.audio.InkMarkBlock
import io.github.parthkinkar.openink.canvas.InkLayerBlock
import io.github.parthkinkar.openink.canvas.InkLinkBlock
import io.github.parthkinkar.openink.model.NOTES_LAYER_ID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.CRC32

class InkLayerBlockTest {
    private fun encode(layers: List<String?>): ByteArray = bytes { InkLayerBlock.write(it, layers) }

    private fun bytes(write: (DataOutputStream) -> Unit): ByteArray =
        ByteArrayOutputStream().also { write(DataOutputStream(it)) }.toByteArray()

    private fun data(bytes: ByteArray) = DataInputStream(ByteArrayInputStream(bytes))

    private fun decode(bytes: ByteArray, count: Int): Map<Int, String> = InkLayerBlock.read(data(bytes), count)

    @Test fun noExtraLayersKeepExistingBytes() {
        assertArrayEquals(ByteArray(0), encode(emptyList()))
        assertArrayEquals(ByteArray(0), encode(listOf(NOTES_LAYER_ID, null, NOTES_LAYER_ID)))
        assertTrue(decode(ByteArray(0), 2).isEmpty())
    }

    @Test fun sparseMembershipRoundTripsWithItsExactIndexes() {
        val longId = "a".repeat(128)
        val layers = listOf(NOTES_LAYER_ID, "a-1", "b_2", null, "a-1", longId)
        val expected = mapOf(1 to "a-1", 2 to "b_2", 4 to "a-1", 5 to longId)
        assertEquals(expected, decode(encode(layers), layers.size))
        assertArrayEquals(encode(layers), encode(layers))
    }

    /** All earlier metadata blocks are independent and retain their old bytes. */
    @Test fun allCombinationsOfPriorBlocksStillReadAndLeaveTheNewTail() {
        val layers = listOf(NOTES_LAYER_ID, "corrections", "own_notes")
        val n = layers.size
        val newTail = encode(layers)
        for (mark in listOf<InkMark?>(null, InkMark("r2", 7))) {
            for (date in listOf(0L, 123L)) {
                for (link in listOf(null, "badge1")) {
                    val oldBytes = bytes {
                        InkMarkBlock.write(it, listOf(null, mark, null))
                        InkDateBlock.write(it, listOf(0L, date, 0L))
                        InkLinkBlock.write(it, listOf(null, null, link))
                    }
                    fun readOld(d: DataInputStream) {
                        assertEquals(mark?.let { mapOf(1 to it) }.orEmpty(), InkMarkBlock.read(d))
                        assertEquals(if (date != 0L) mapOf(1 to date) else emptyMap(), InkDateBlock.read(d))
                        assertEquals(link?.let { mapOf(2 to it) }.orEmpty(), InkLinkBlock.read(d))
                    }

                    // Old reader on new file: no metadata lost, it leaves the tail alone.
                    val oldReader = data(oldBytes + newTail)
                    readOld(oldReader)
                    assertArrayEquals(newTail, oldReader.readBytes())

                    // New reader on old file, including one re-saved by an older writer:
                    // there are no extra memberships and therefore everything is Notes.
                    val oldFile = data(oldBytes)
                    readOld(oldFile)
                    assertTrue(InkLayerBlock.read(oldFile, n).isEmpty())

                    // New reader on new file has all old blocks plus layer membership.
                    val newFile = data(oldBytes + newTail)
                    readOld(newFile)
                    assertEquals(mapOf(1 to "corrections", 2 to "own_notes"), InkLayerBlock.read(newFile, n))
                }
            }
        }
    }

    @Test fun unfamiliarMagicIsNotConsumed() {
        val laterBlock = byteArrayOf(1, 2, 3, 4, 5, 6)
        val stream = data(laterBlock)
        assertTrue(InkLayerBlock.read(stream, 2).isEmpty())
        assertArrayEquals(laterBlock, stream.readBytes())
    }

    @Test fun aDamagedOrPartialTrailerNeverReturnsSomeAssignments() {
        val good = encode(listOf("a", "b", NOTES_LAYER_ID, "c"))
        for (keep in 0 until good.size) {
            assertTrue("truncated at $keep", decode(good.copyOf(keep), 4).isEmpty())
        }
        for (i in good.indices) {
            val damaged = good.clone()
            damaged[i] = (damaged[i].toInt() xor 1).toByte()
            assertTrue("damaged at $i", decode(damaged, 4).isEmpty())
        }
    }

    /** Build a malicious payload with a valid checksum to test structural bounds as well. */
    private fun badPayload(write: (DataOutputStream) -> Unit): ByteArray {
        val payload = bytes(write)
        return bytes {
            it.writeInt(0x4c415952)
            it.write(payload)
            it.writeInt(CRC32().apply { update(payload) }.value.toInt())
        }
    }

    @Test fun impossibleCountsAndIndexesAreRejected() {
        for (count in listOf(Int.MIN_VALUE, -1, 0, 3, Int.MAX_VALUE)) {
            assertTrue(decode(badPayload { it.writeInt(count) }, 2).isEmpty())
        }
        for (index in listOf(-1, 2, Int.MAX_VALUE)) {
            assertTrue(decode(badPayload { it.writeInt(1); it.writeInt(index); it.writeUTF("a") }, 2).isEmpty())
        }
        for (indexes in listOf(listOf(0, 0), listOf(1, 0))) {
            val b = badPayload {
                it.writeInt(indexes.size)
                for (index in indexes) {
                    it.writeInt(index)
                    it.writeUTF("a")
                }
            }
            assertTrue(decode(b, 2).isEmpty())
        }
    }

    @Test fun invalidIdsNeverBecomeAssignments() {
        for (id in listOf("", NOTES_LAYER_ID, ".", "..", "bad/id", "bad id", "é", "a".repeat(129), "a\u0000b")) {
            val b = badPayload { it.writeInt(1); it.writeInt(0); it.writeUTF(id) }
            assertTrue("invalid id $id", decode(b, 1).isEmpty())
            assertArrayEquals(ByteArray(0), encode(listOf(id)))
        }
    }
}
