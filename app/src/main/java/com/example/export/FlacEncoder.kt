package com.example.export

import java.io.OutputStream
import java.security.MessageDigest

/**
 * Encodeur FLAC sans perte pur Kotlin (RFC 9639, PCM 16-bit stéréo).
 * Utilise des sous-trames VERBATIM et CONSTANT conformes au standard FLAC,
 * avec sommes de contrôle CRC-8 (en-tête), CRC-16 (trame) et empreinte MD5 audio.
 */
object FlacEncoder {

    private const val BLOCK_SIZE = 4096

    fun encodePcm16Stereo(
        interleavedPcm: ShortArray,
        sampleRate: Int,
        output: OutputStream,
        onProgress: ((Float) -> Unit)? = null,
    ): Long {
        val totalFrames = (interleavedPcm.size / 2).toLong().coerceAtLeast(1L)
        val safeSr = sampleRate.coerceIn(8000, 192000)

        // Calcul MD5 des échantillons PCM 16-bit little-endian (conformité FLAC STREAMINFO)
        val md5 = computePcmMd5(interleavedPcm)

        var bytesWritten = 0L
        // Marqueur fLaC
        val magic = byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte())
        output.write(magic)
        bytesWritten += 4L

        // Bloc metadata STREAMINFO (type 0, last-metadata-block = 1, taille = 34 octets)
        val headerAndStreamInfo = ByteArray(4 + 34)
        headerAndStreamInfo[0] = 0x80.toByte() // isLast=1, type=0
        headerAndStreamInfo[1] = 0
        headerAndStreamInfo[2] = 0
        headerAndStreamInfo[3] = 34

        // min blocksize = 16, max blocksize = BLOCK_SIZE
        headerAndStreamInfo[4] = 0
        headerAndStreamInfo[5] = 16
        headerAndStreamInfo[6] = (BLOCK_SIZE shr 8).toByte()
        headerAndStreamInfo[7] = (BLOCK_SIZE and 0xFF).toByte()
        // min/max frame size = 0 (inconnu) -> bytes 8..13 à 0

        // Bytes 14..21 (64 bits) :
        // sampleRate (20 bits) | (channels-1) (3 bits) | (bps-1) (5 bits) | totalSamples (36 bits)
        val chMinus1 = 1L // stéréo => 2 - 1 = 1
        val bpsMinus1 = 15L // 16-bit => 16 - 1 = 15
        val packed = ((safeSr.toLong() and 0xFFFFFL) shl 44) or
            ((chMinus1 and 0x7L) shl 41) or
            ((bpsMinus1 and 0x1FL) shl 36) or
            (totalFrames and 0xFFFFFFFFFL)
        for (i in 0 until 8) {
            headerAndStreamInfo[14 + i] = ((packed shr (56 - i * 8)) and 0xFFL).toByte()
        }
        System.arraycopy(md5, 0, headerAndStreamInfo, 22, 16)
        output.write(headerAndStreamInfo)
        bytesWritten += headerAndStreamInfo.size.toLong()

        val srCode = sampleRateCode(safeSr)
        val leftBuf = ShortArray(BLOCK_SIZE)
        val rightBuf = ShortArray(BLOCK_SIZE)
        val frameOut = ByteArray(64 + BLOCK_SIZE * 2 * 2)

        var frameOffset = 0L
        var frameNumber = 0L
        while (frameOffset < totalFrames) {
            val count = minOf(BLOCK_SIZE.toLong(), totalFrames - frameOffset).toInt()
            for (i in 0 until count) {
                val base = ((frameOffset + i).toInt()) * 2
                leftBuf[i] = if (base < interleavedPcm.size) interleavedPcm[base] else 0
                rightBuf[i] = if (base + 1 < interleavedPcm.size) interleavedPcm[base + 1] else 0
            }

            val bw = BitWriter(frameOut)
            // Sync code 0x3FFE (14 bits), reserved=0 (1 bit), blocking strategy=1 (variable-blocksize for arbitrary last frame) -> 0xFFF9
            bw.writeBits(0xFFF9, 16)

            val bsCode = blockSizeCode(count)
            bw.writeBits(bsCode, 4)
            bw.writeBits(srCode, 4)
            bw.writeBits(0x1, 4) // 2 canaux indépendants L/R
            bw.writeBits(0x4, 3) // 16-bit par échantillon
            bw.writeBits(0, 1)   // reserved

            // Frame/sample number UTF-8 codé (en variable block size = numéro d'échantillon ou trame)
            writeUtf8Number(bw, frameOffset)

            // Block size 16-bit si bsCode == 7
            if (bsCode == 6) {
                bw.writeBits(count - 1, 8)
            } else if (bsCode == 7) {
                bw.writeBits(count - 1, 16)
            }
            // Sample rate si srCode >= 12
            when (srCode) {
                12 -> bw.writeBits(safeSr / 1000, 8)
                13 -> bw.writeBits(safeSr, 16)
                14 -> bw.writeBits(safeSr / 10, 16)
            }

            // CRC-8 sur l'en-tête de trame (octets 0..bw.byteCount()-1)
            val headerLen = bw.bytePos
            val crc8 = computeCrc8(frameOut, 0, headerLen)
            bw.writeBits(crc8, 8)

            // Sous-trame gauche + sous-trame droite (CONSTANT si constant, sinon VERBATIM)
            writeSubframe(bw, leftBuf, count)
            writeSubframe(bw, rightBuf, count)

            // Alignement octet avant CRC-16
            bw.alignToByte()
            val bodyLen = bw.bytePos
            val crc16 = computeCrc16(frameOut, 0, bodyLen)
            bw.writeBits(crc16, 16)

            val frameLen = bw.bytePos
            output.write(frameOut, 0, frameLen)
            bytesWritten += frameLen.toLong()
            frameOffset += count.toLong()
            frameNumber++
            onProgress?.invoke((frameOffset.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f))
        }
        output.flush()
        onProgress?.invoke(1f)
        return bytesWritten
    }

    private fun writeSubframe(bw: BitWriter, samples: ShortArray, count: Int) {
        val first = samples[0]
        var allSame = true
        for (i in 1 until count) {
            if (samples[i] != first) {
                allSame = false
                break
            }
        }
        if (allSame) {
            // Subframe header: 0 (pad) | 000000 (CONSTANT) | 0 (no wasted bits) = 0x00
            bw.writeBits(0x00, 8)
            bw.writeBits(first.toInt() and 0xFFFF, 16)
        } else {
            // Subframe header: 0 (pad) | 000001 (VERBATIM) | 0 (no wasted bits) = 0x02
            bw.writeBits(0x02, 8)
            for (i in 0 until count) {
                bw.writeBits(samples[i].toInt() and 0xFFFF, 16)
            }
        }
    }

    private fun sampleRateCode(sr: Int): Int = when (sr) {
        88200 -> 1
        176400 -> 2
        192000 -> 3
        8000 -> 4
        16000 -> 5
        22050 -> 6
        24000 -> 7
        32000 -> 8
        44100 -> 9
        48000 -> 10
        96000 -> 11
        else -> if (sr in 8000..65535) 13 else 10
    }

    private fun blockSizeCode(count: Int): Int = when (count) {
        192 -> 1
        576 -> 2
        1152 -> 3
        2304 -> 4
        4608 -> 5
        256 -> 8
        512 -> 9
        1024 -> 10
        2048 -> 11
        4096 -> 12
        8192 -> 13
        16384 -> 14
        32768 -> 15
        else -> if (count <= 256) 6 else 7
    }

    private fun writeUtf8Number(bw: BitWriter, v: Long) {
        when {
            v < 0x80L -> bw.writeBits(v.toInt(), 8)
            v < 0x800L -> {
                bw.writeBits((0xC0 or ((v shr 6).toInt() and 0x1F)), 8)
                bw.writeBits((0x80 or (v.toInt() and 0x3F)), 8)
            }
            v < 0x10000L -> {
                bw.writeBits((0xE0 or ((v shr 12).toInt() and 0x0F)), 8)
                bw.writeBits((0x80 or ((v shr 6).toInt() and 0x3F)), 8)
                bw.writeBits((0x80 or (v.toInt() and 0x3F)), 8)
            }
            v < 0x200000L -> {
                bw.writeBits((0xF0 or ((v shr 18).toInt() and 0x07)), 8)
                bw.writeBits((0x80 or ((v shr 12).toInt() and 0x3F)), 8)
                bw.writeBits((0x80 or ((v shr 6).toInt() and 0x3F)), 8)
                bw.writeBits((0x80 or (v.toInt() and 0x3F)), 8)
            }
            v < 0x4000000L -> {
                bw.writeBits((0xF8 or ((v shr 24).toInt() and 0x03)), 8)
                bw.writeBits((0x80 or ((v shr 18).toInt() and 0x3F)), 8)
                bw.writeBits((0x80 or ((v shr 12).toInt() and 0x3F)), 8)
                bw.writeBits((0x80 or ((v shr 6).toInt() and 0x3F)), 8)
                bw.writeBits((0x80 or (v.toInt() and 0x3F)), 8)
            }
            else -> {
                bw.writeBits((0xFC or ((v shr 30).toInt() and 0x01)), 8)
                bw.writeBits((0x80 or ((v shr 24).toInt() and 0x3F)), 8)
                bw.writeBits((0x80 or ((v shr 18).toInt() and 0x3F)), 8)
                bw.writeBits((0x80 or ((v shr 12).toInt() and 0x3F)), 8)
                bw.writeBits((0x80 or ((v shr 6).toInt() and 0x3F)), 8)
                bw.writeBits((0x80 or (v.toInt() and 0x3F)), 8)
            }
        }
    }

    private fun computePcmMd5(pcm: ShortArray): ByteArray {
        val md = MessageDigest.getInstance("MD5")
        val chunk = ByteArray(4096)
        var pos = 0
        var i = 0
        while (i < pcm.size) {
            val s = pcm[i].toInt()
            chunk[pos++] = (s and 0xFF).toByte()
            chunk[pos++] = ((s shr 8) and 0xFF).toByte()
            if (pos >= chunk.size) {
                md.update(chunk, 0, pos)
                pos = 0
            }
            i++
        }
        if (pos > 0) md.update(chunk, 0, pos)
        return md.digest()
    }

    private val crc8Table = IntArray(256) { idx ->
        var crc = idx
        for (b in 0 until 8) {
            crc = if ((crc and 0x80) != 0) ((crc shl 1) xor 0x07) and 0xFF else (crc shl 1) and 0xFF
        }
        crc
    }

    private val crc16Table = IntArray(256) { idx ->
        var crc = idx shl 8
        for (b in 0 until 8) {
            crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x8005) and 0xFFFF else (crc shl 1) and 0xFFFF
        }
        crc
    }

    private fun computeCrc8(data: ByteArray, offset: Int, len: Int): Int {
        var crc = 0
        for (i in offset until (offset + len)) {
            crc = crc8Table[(crc xor (data[i].toInt() and 0xFF)) and 0xFF]
        }
        return crc and 0xFF
    }

    private fun computeCrc16(data: ByteArray, offset: Int, len: Int): Int {
        var crc = 0
        for (i in offset until (offset + len)) {
            val b = data[i].toInt() and 0xFF
            crc = ((crc shl 8) xor crc16Table[((crc ushr 8) xor b) and 0xFF]) and 0xFFFF
        }
        return crc and 0xFFFF
    }

    private class BitWriter(private val buf: ByteArray) {
        var bytePos: Int = 0
            private set
        private var bitAccum: Int = 0
        private var bitCount: Int = 0

        fun writeBits(value: Int, numBits: Int) {
            var remaining = numBits
            while (remaining > 0) {
                val space = 8 - bitCount
                val take = minOf(remaining, space)
                val shift = remaining - take
                val bits = (value ushr shift) and ((1 shl take) - 1)
                bitAccum = (bitAccum shl take) or bits
                bitCount += take
                remaining -= take
                if (bitCount == 8) {
                    buf[bytePos++] = bitAccum.toByte()
                    bitAccum = 0
                    bitCount = 0
                }
            }
        }

        fun alignToByte() {
            if (bitCount > 0) {
                buf[bytePos++] = (bitAccum shl (8 - bitCount)).toByte()
                bitAccum = 0
                bitCount = 0
            }
        }
    }
}
