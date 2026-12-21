package com.kaique.acmodvalidator

import java.nio.ByteBuffer
import java.nio.ByteOrder

object AcdUnpacker {
    private const val MAX_FILE_BYTES = 512 * 1024

    fun generateKey(folderName: String): ByteArray {
        val name = folderName.lowercase()
        if (name.isEmpty()) return ByteArray(0)

        val o1 = name.sumOf { it.code } and 0xFF

        var v2 = 0
        for (i in 0 until name.length - 1 step 2) {
            v2 = (v2 * name[i].code) - name[i + 1].code
        }
        val o2 = v2 and 0xFF

        var v3 = 0
        for (i in 1 until name.length - 3 step 3) {
            v3 *= name[i].code
            val div = name[i + 1].code + 27
            if (div != 0) v3 /= div
            v3 = -27 - name[i - 1].code + v3
        }
        val o3 = v3 and 0xFF

        var v4 = 5763
        for (i in 1 until name.length) {
            v4 -= name[i].code
        }
        val o4 = v4 and 0xFF

        var v5 = 66
        for (i in 1 until name.length - 4 step 4) {
            v5 = (name[i].code + 15) * v5 * (name[i - 1].code + 15) + 22
        }
        val o5 = v5 and 0xFF

        var v6 = 101
        for (i in 0 until name.length - 2 step 2) {
            v6 -= name[i].code
        }
        val o6 = v6 and 0xFF

        var v7 = 171
        for (i in 0 until name.length - 2 step 2) {
            v7 %= name[i].code
        }
        val o7 = v7 and 0xFF

        var v8 = 171
        for (i in 0 until name.length - 1) {
            v8 = (v8 / name[i].code) + name[i + 1].code
        }
        val o8 = v8 and 0xFF

        return listOf(o1, o2, o3, o4, o5, o6, o7, o8).joinToString("-").toByteArray(Charsets.US_ASCII)
    }

    fun unpack(data: ByteArray, folderName: String): Map<String, String> =
        unpackAllRaw(data, folderName)
            .filterKeys {
                it.endsWith(".ini", true) || it.endsWith(".lut", true) || it.endsWith(".rto", true)
            }
            .mapValues { String(it.value, Charsets.UTF_8) }

    fun unpackAllRaw(data: ByteArray, folderName: String): Map<String, ByteArray> {
        val key = generateKey(folderName)
        if (key.isEmpty() || data.size < 8) {
            throw IllegalArgumentException("data.acd inválido ou muito pequeno.")
        }

        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val first = buf.int
        if (first < 0) {
            if (buf.remaining() < 4) throw IllegalArgumentException("Cabeçalho ACD incompleto.")
            buf.int
        } else {
            buf.position(0)
        }

        val out = LinkedHashMap<String, ByteArray>()
        var fileCount = 0
        while (buf.remaining() >= 4 && fileCount < 512) {
            val nameLen = buf.int
            if (nameLen <= 0 || nameLen > 260 || buf.remaining() < nameLen + 4) break

            val nameBytes = ByteArray(nameLen)
            buf.get(nameBytes)
            val fileName = String(nameBytes, Charsets.UTF_8)

            val contentLen = buf.int
            if (contentLen < 0 || contentLen > 4 * 1024 * 1024 || buf.remaining() < contentLen * 4L) {
                throw IllegalArgumentException("Entrada corrompida dentro de data.acd: $fileName")
            }

            if (contentLen <= MAX_FILE_BYTES) {
                val decoded = ByteArray(contentLen)
                for (i in 0 until contentLen) {
                    val encByte = buf.int and 0xFF
                    val kByte = key[i % key.size].toInt() and 0xFF
                    decoded[i] = ((encByte - kByte) and 0xFF).toByte()
                }
                out[fileName] = decoded
            } else {
                buf.position(buf.position() + contentLen * 4)
            }
            fileCount++
        }

        return out
    }
}
