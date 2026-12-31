package io.github.parthkinkar.openink.canvas

import io.github.parthkinkar.openink.model.NOTES_LAYER_ID
import io.github.parthkinkar.openink.model.isLayerId
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.CheckedOutputStream

/**
 * Optional tail of the version-1 ink file, after audio marks, dates and links.
 * With no extra layers this writes no bytes; an older reader stops before it and can
 * still read every stroke. If the older reader saves the file, membership is lost.
 *
 * ```
 * int  magic "LAYR"
 * int  count of non-default assignments
 * for each, in ascending stroke-index order: int index, UTF layer id (bounded ASCII)
 * int  CRC32 of count and assignments
 * ```
 *
 * Invalid or incomplete tails are ignored as a unit. A partly decoded tail could
 * otherwise send the wrong writing to a hidden layer. The ink itself is untouched.
 */
object InkLayerBlock {
    private const val MAGIC = 0x4c415952 // "LAYR"
    private const val MAX_ID_LENGTH = 128

    private fun extraLayer(id: String?): Boolean =
        id != null && id != NOTES_LAYER_ID && isLayerId(id)

    fun write(out: DataOutputStream, layers: List<String?>) {
        val count = layers.count(::extraLayer)
        if (count == 0) return
        out.writeInt(MAGIC)
        val checksum = CRC32()
        val payload = DataOutputStream(CheckedOutputStream(out, checksum))
        payload.writeInt(count)
        layers.forEachIndexed { index, id ->
            if (id != null && extraLayer(id)) {
                payload.writeInt(index)
                payload.writeUTF(id)
            }
        }
        out.writeInt(checksum.value.toInt())
    }

    /** Returns only the non-default assignments; [data] supports mark/reset. */
    fun read(data: DataInputStream, strokeCount: Int): Map<Int, String> {
        return try {
            data.mark(4)
            if (data.readInt() != MAGIC) {
                data.reset()
                return emptyMap()
            }
            val checksum = CRC32()
            val payload = DataInputStream(CheckedInputStream(data, checksum))
            val count = payload.readInt()
            require(count in 1..strokeCount)
            val assignments = HashMap<Int, String>()
            var previous = -1
            repeat(count) {
                val index = payload.readInt()
                require(index in 0 until strokeCount && index > previous)
                previous = index
                // For ASCII ids, writeUTF is precisely a 2-byte length and the bytes.
                // Check the length before allocating and reject all malformed ids.
                val length = payload.readUnsignedShort()
                require(length in 1..MAX_ID_LENGTH)
                val bytes = ByteArray(length).also(payload::readFully)
                val id = String(bytes, Charsets.US_ASCII)
                require(extraLayer(id))
                assignments[index] = id
            }
            val actual = checksum.value.toInt()
            if (data.readInt() == actual) assignments else emptyMap()
        } catch (_: IOException) {
            emptyMap()
        } catch (_: IllegalArgumentException) {
            emptyMap()
        }
    }
}
