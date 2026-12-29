/*
 * Copyright (C) 2026 Synergy contributors
 *
 * Based on Xefise/redmi-buds-bar (commit 85d5211, AGPL-3.0-or-later),
 * which is a port of Gadgetbridge's Xiaomi/Redmi Buds protocol implementation (AGPL-3.0-or-later).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License / GNU Affero General
 * Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.aotlover9baseeth.synergy.protocol.redmi

import java.security.SecureRandom

/**
 * Challenge/response authentication for Redmi/Xiaomi Buds: a Bluetooth-flavoured
 * 128-bit, 8-round SAFER+ variant ported from `Xefise/redmi-buds-bar` (`Authentication.swift`)
 * and `Gadgetbridge` (`Authentication.java`).
 *
 * The 16-byte challenge acts as the key, and the encrypted plaintext is a fixed 16-byte block.
 */
object RedmiAuth {
    /** Size in bytes of both challenges and computed authentication responses. */
    const val BLOCK_SIZE: Int = 16

    private const val PATTERN: Int = 0x9999

    private val sequence: IntArray = intArrayOf(
        0x11, 0x22, 0x33, 0x33, 0x22, 0x11, 0x11, 0x22,
        0x33, 0x33, 0x22, 0x11, 0x11, 0x22, 0x33, 0x33,
    )

    private val coefficients: Array<IntArray> = arrayOf(
        intArrayOf(2, 1, 1, 1, 4, 2, 1, 1, 2, 2, 4, 2, 4, 4, 16, 8),
        intArrayOf(2, 1, 1, 1, 4, 2, 1, 1, 1, 1, 2, 1, 2, 2, 8, 4),
        intArrayOf(1, 1, 4, 2, 2, 2, 4, 2, 16, 8, 4, 4, 2, 1, 1, 1),
        intArrayOf(1, 1, 4, 2, 1, 1, 2, 1, 8, 4, 2, 2, 2, 1, 1, 1),
        intArrayOf(16, 8, 2, 2, 4, 2, 4, 4, 1, 1, 4, 2, 1, 1, 2, 1),
        intArrayOf(8, 4, 1, 1, 2, 1, 2, 2, 1, 1, 4, 2, 1, 1, 2, 1),
        intArrayOf(2, 2, 4, 2, 4, 4, 16, 8, 2, 1, 1, 1, 4, 2, 1, 1),
        intArrayOf(1, 1, 2, 1, 2, 2, 8, 4, 2, 1, 1, 1, 4, 2, 1, 1),
        intArrayOf(4, 2, 4, 4, 16, 8, 2, 2, 1, 1, 2, 1, 1, 1, 4, 2),
        intArrayOf(2, 1, 2, 2, 8, 4, 1, 1, 1, 1, 2, 1, 1, 1, 4, 2),
        intArrayOf(4, 4, 16, 8, 1, 1, 2, 1, 4, 2, 1, 1, 4, 2, 2, 2),
        intArrayOf(2, 2, 8, 4, 1, 1, 2, 1, 4, 2, 1, 1, 2, 1, 1, 1),
        intArrayOf(1, 1, 2, 1, 1, 1, 4, 2, 4, 4, 16, 8, 2, 2, 4, 2),
        intArrayOf(1, 1, 2, 1, 1, 1, 4, 2, 2, 2, 8, 4, 1, 1, 2, 1),
        intArrayOf(4, 2, 1, 1, 2, 1, 1, 1, 4, 2, 2, 2, 16, 8, 4, 4),
        intArrayOf(4, 2, 1, 1, 2, 1, 1, 1, 2, 1, 1, 1, 8, 4, 2, 2),
    )

    private class Tables(
        val biasMatrix: Array<IntArray>,
        val exp: IntArray,
        val log: IntArray,
    )

    private val tables: Tables = makeTables()

    private fun modPow(base: Int, exponent: Int, modulus: Int): Int {
        var result = 1
        var b = base % modulus
        var e = exponent
        while (e > 0) {
            if ((e and 1) == 1) {
                result = (result * b) % modulus
            }
            b = (b * b) % modulus
            e = e ushr 1
        }
        return result
    }

    private fun makeTables(): Tables {
        val bias = Array(16) { i ->
            IntArray(16) { j ->
                val exponent = 17 * (i + 2) + (j + 1)
                val inner = modPow(45, exponent, 257)
                val value = modPow(45, inner, 257)
                if (value == 256) 0 else value
            }
        }

        val exp = IntArray(256) { i ->
            if (i == 128) 0 else modPow(45, i, 257) and 0xFF
        }

        val log = IntArray(256)
        log[0] = 128
        for (i in 1 until 256) {
            val value = modPow(45, i, 257)
            if (value != 256) {
                log[value] = i
            }
        }
        return Tables(biasMatrix = bias, exp = exp, log = log)
    }

    private fun usesXorMode(index: Int): Boolean = ((1 shl index) and PATTERN) != 0

    private fun keySchedule(challenge: ByteArray): Array<IntArray> {
        val key = IntArray(BLOCK_SIZE) { i -> challenge[i].toInt() and 0xFF }
        key[15] = key[15] xor 6

        val keys = Array(17) { IntArray(BLOCK_SIZE) }
        keys[0] = key.copyOf()

        val register = IntArray(17)
        var parity = 0
        for (i in 0 until BLOCK_SIZE) {
            register[i] = key[i]
            parity = parity xor key[i]
        }
        register[16] = parity

        for (keyIndex in 1..16) {
            for (i in 0 until 17) {
                val value = register[i]
                // Rotate 8-bit unsigned byte right by 5 bits (left by 3 bits).
                register[i] = ((value ushr 5) or (value shl 3)) and 0xFF
            }
            val next = IntArray(BLOCK_SIZE)
            for (i in 0 until BLOCK_SIZE) {
                next[i] = (register[(keyIndex + i) % 17] + tables.biasMatrix[keyIndex - 1][i]) and 0xFF
            }
            keys[keyIndex] = next
        }
        return keys
    }

    private fun encrypt(plaintext: IntArray, keys: Array<IntArray>): ByteArray {
        val c = plaintext.copyOf()
        for (round in 0 until 8) {
            if (round == 2) {
                for (i in 0 until BLOCK_SIZE) {
                    c[i] = if (usesXorMode(i)) c[i] xor plaintext[i] else (c[i] + plaintext[i]) and 0xFF
                }
            }
            for (i in 0 until BLOCK_SIZE) {
                val k = keys[round * 2][i]
                c[i] = if (usesXorMode(i)) c[i] xor k else (c[i] + k) and 0xFF
            }
            for (i in 0 until BLOCK_SIZE) {
                c[i] = if (usesXorMode(i)) tables.exp[c[i]] else tables.log[c[i]]
            }
            for (i in 0 until BLOCK_SIZE) {
                val k = keys[round * 2 + 1][i]
                c[i] = if (usesXorMode(i)) (k + c[i]) and 0xFF else k xor c[i]
            }
            val copy = c.copyOf()
            for (i in 0 until BLOCK_SIZE) {
                var sum = 0
                for (j in 0 until BLOCK_SIZE) {
                    // Match Swift `Int(Int8(bitPattern: copy[j]))`: sign-extend 8-bit byte before dot product.
                    val signedByte = copy[j].toByte().toInt()
                    sum = (sum + coefficients[i][j] * signedByte) and 0xFF
                }
                c[i] = sum
            }
        }
        for (i in 0 until BLOCK_SIZE) {
            val k = keys[16][i]
            c[i] = if (usesXorMode(i)) k xor c[i] else (c[i] + k) and 0xFF
        }
        return ByteArray(BLOCK_SIZE) { i -> c[i].toByte() }
    }

    /** Generates a cryptographically random 16-byte authentication challenge. */
    fun randomChallenge(random: SecureRandom = SecureRandom()): ByteArray {
        return ByteArray(BLOCK_SIZE).also { random.nextBytes(it) }
    }

    /**
     * Computes the 16-byte authentication response for a 16-byte [challenge].
     * Returns an empty [ByteArray] if [challenge] does not have size [BLOCK_SIZE].
     */
    fun computeResponse(challenge: ByteArray): ByteArray {
        if (challenge.size != BLOCK_SIZE) return ByteArray(0)
        return encrypt(sequence, keySchedule(challenge))
    }
}
