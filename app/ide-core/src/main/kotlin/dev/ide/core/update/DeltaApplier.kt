package dev.ide.core.update

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.InflaterInputStream

/**
 * Rebuilds a new APK from the APK that is installed now plus a `CADELTA1` patch, so an update only
 * downloads the changed bytes. The format is the one `tools/apk-delta/make_delta.py` writes:
 *
 *   magic "CADELTA1" | oldSize u64 | newSize u64 | newSha256 (32) | zlib( ops )   (little-endian)
 *   op 0 = COPY: offset u64, length u32 (bytes from the installed APK)
 *   op 1 = DATA: length u32, bytes     (bytes shipped in the patch)
 *
 * Returns false on any mismatch and leaves no partial file behind, so the caller can fall back to the
 * full APK download. Only [outFile] is written; [baseApk] and [delta] are read.
 */
object DeltaApplier {
    private val MAGIC = "CADELTA1".toByteArray(Charsets.US_ASCII)
    private const val HEADER = 8 + 8 + 8 + 32
    private const val CHUNK = 64 * 1024

    fun apply(baseApk: File, delta: File, outFile: File, expectedSha256: String): Boolean {
        val part = File(outFile.parentFile, outFile.name + ".part")
        return try {
            val ok = run(baseApk, delta, part, expectedSha256)
            if (ok) {
                outFile.delete()
                part.renameTo(outFile)
            } else {
                part.delete()
                false
            }
        } catch (e: Exception) {
            part.delete()
            false
        }
    }

    private fun run(baseApk: File, delta: File, part: File, expectedSha256: String): Boolean {
        FileInputStream(delta).use { raw ->
            val header = ByteArray(HEADER)
            if (!readFully(raw, header)) return false
            if (!header.copyOfRange(0, 8).contentEquals(MAGIC)) return false
            val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            bb.position(8)
            val oldSize = bb.long
            val newSize = bb.long
            val wantSha = header.copyOfRange(24, 56)
            if (baseApk.length() != oldSize) return false

            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            RandomAccessFile(baseApk, "r").use { base ->
                BufferedOutputStream(FileOutputStream(part)).use { out ->
                    val buf = ByteArray(CHUNK)
                    InflaterInputStream(raw).use { body ->
                        while (true) {
                            val kind = body.read()
                            if (kind < 0) break
                            when (kind) {
                                0 -> {
                                    val offset = readLe(body, 8)
                                    val length = readLe(body, 4)
                                    if (offset < 0 || length < 0 || offset + length > oldSize) return false
                                    base.seek(offset)
                                    var left = length
                                    while (left > 0) {
                                        val n = minOf(left, CHUNK.toLong()).toInt()
                                        base.readFully(buf, 0, n)
                                        out.write(buf, 0, n)
                                        digest.update(buf, 0, n)
                                        left -= n
                                        written += n
                                    }
                                }
                                1 -> {
                                    var left = readLe(body, 4)
                                    if (left < 0) return false
                                    while (left > 0) {
                                        val n = minOf(left, CHUNK.toLong()).toInt()
                                        if (!readFully(body, buf, n)) return false
                                        out.write(buf, 0, n)
                                        digest.update(buf, 0, n)
                                        left -= n
                                        written += n
                                    }
                                }
                                else -> return false
                            }
                        }
                    }
                }
            }
            if (written != newSize) return false
            val got = digest.digest()
            return got.contentEquals(wantSha) &&
                got.joinToString("") { "%02x".format(it) }.equals(expectedSha256, ignoreCase = true)
        }
    }

    private fun readLe(input: InputStream, bytes: Int): Long {
        var value = 0L
        for (i in 0 until bytes) {
            val b = input.read()
            if (b < 0) throw java.io.EOFException()
            value = value or (b.toLong() shl (8 * i))
        }
        return value
    }

    private fun readFully(input: InputStream, into: ByteArray, count: Int = into.size): Boolean {
        var off = 0
        while (off < count) {
            val n = input.read(into, off, count - off)
            if (n < 0) return false
            off += n
        }
        return true
    }
}
