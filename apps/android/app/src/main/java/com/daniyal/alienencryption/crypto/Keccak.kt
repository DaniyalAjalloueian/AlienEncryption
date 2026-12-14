package com.daniyal.alienencryption.crypto

/**
 * Pure-Kotlin Keccak-f[1600] sponge implementing SHA3-256, SHA3-512, SHAKE128, and SHAKE256
 * (NIST FIPS 202) for cross-API-level ML-KEM-768 support.
 */
object Keccak {
  private val RC = longArrayOf(
    0x0000000000000001L, 0x0000000000008082L, -0x7fffffffffff7f76L, -0x7fffffff7fff8000L,
    0x000000000000808bL, 0x0000000080000001L, -0x7fffffff7fff7f7fL, -0x7fffffffffff7ff7L,
    0x000000000000008aL, 0x0000000000000088L, 0x0000000080008009L, 0x000000008000000aL,
    0x000000008000808bL, -0x7fffffffffffff75L, -0x7fffffffffff7f77L, -0x7fffffffffff7ffdL,
    -0x7fffffffffff7ffeL, -0x7fffffffffffff80L, 0x000000000000800aL, -0x7fffffff7ffffff6L,
    -0x7fffffff7fff7f7fL, -0x7fffffffffff7f80L, 0x0000000080000001L, -0x7fffffff7fff7ff8L,
  )

  private val RHO = intArrayOf(
    0, 1, 62, 28, 27,
    36, 44, 6, 55, 20,
    3, 10, 43, 25, 39,
    41, 45, 15, 21, 8,
    18, 2, 61, 56, 14,
  )

  private fun rotl64(x: Long, n: Int): Long =
    if (n == 0) x else (x shl n) or (x ushr (64 - n))

  private fun keccakF1600(state: LongArray) {
    val c = LongArray(5)
    val d = LongArray(5)
    val b = LongArray(25)

    for (round in 0 until 24) {
      // Theta
      for (x in 0 until 5) {
        c[x] = state[x] xor state[x + 5] xor state[x + 10] xor state[x + 15] xor state[x + 20]
      }
      for (x in 0 until 5) {
        d[x] = c[(x + 4) % 5] xor rotl64(c[(x + 1) % 5], 1)
      }
      for (i in 0 until 25) {
        state[i] = state[i] xor d[i % 5]
      }

      // Rho & Pi
      for (y in 0 until 5) {
        for (x in 0 until 5) {
          val idx = x + 5 * y
          val newX = y
          val newY = (2 * x + 3 * y) % 5
          b[newX + 5 * newY] = rotl64(state[idx], RHO[idx])
        }
      }

      // Chi
      for (y in 0 until 5) {
        val row = 5 * y
        for (x in 0 until 5) {
          state[row + x] = b[row + x] xor (b[row + ((x + 1) % 5)].inv() and b[row + ((x + 2) % 5)])
        }
      }

      // Iota
      state[0] = state[0] xor RC[round]
    }
  }

  private fun sponge(rateBytes: Int, domainSep: Int, input: ByteArray, outputLen: Int): ByteArray {
    val state = LongArray(25)
    val block = ByteArray(rateBytes)
    var offset = 0

    while (offset + rateBytes <= input.size) {
      for (i in 0 until rateBytes / 8) {
        state[i] = state[i] xor loadLe64(input, offset + i * 8)
      }
      keccakF1600(state)
      offset += rateBytes
    }

    val rem = input.size - offset
    block.fill(0)
    System.arraycopy(input, offset, block, 0, rem)
    block[rem] = (block[rem].toInt() xor domainSep).toByte()
    block[rateBytes - 1] = (block[rateBytes - 1].toInt() xor 0x80).toByte()
    for (i in 0 until rateBytes / 8) {
      state[i] = state[i] xor loadLe64(block, i * 8)
    }
    keccakF1600(state)

    val out = ByteArray(outputLen)
    var outOff = 0
    while (outOff < outputLen) {
      val take = minOf(rateBytes, outputLen - outOff)
      val fullWords = take / 8
      for (i in 0 until fullWords) {
        storeLe64(state[i], out, outOff + i * 8)
      }
      val tail = take % 8
      if (tail > 0) {
        var v = state[fullWords]
        for (j in 0 until tail) {
          out[outOff + fullWords * 8 + j] = (v and 0xFFL).toByte()
          v = v ushr 8
        }
      }
      outOff += take
      if (outOff < outputLen) {
        keccakF1600(state)
      }
    }
    return out
  }

  class Xof(private val rateBytes: Int, domainSep: Int, input: ByteArray) {
    private val state = LongArray(25)
    private var buf = ByteArray(rateBytes)
    private var bufPos = 0

    init {
      var offset = 0
      while (offset + rateBytes <= input.size) {
        for (i in 0 until rateBytes / 8) {
          state[i] = state[i] xor loadLe64(input, offset + i * 8)
        }
        keccakF1600(state)
        offset += rateBytes
      }
      val rem = input.size - offset
      val block = ByteArray(rateBytes)
      System.arraycopy(input, offset, block, 0, rem)
      block[rem] = (block[rem].toInt() xor domainSep).toByte()
      block[rateBytes - 1] = (block[rateBytes - 1].toInt() xor 0x80).toByte()
      for (i in 0 until rateBytes / 8) {
        state[i] = state[i] xor loadLe64(block, i * 8)
      }
      squeezeBlock()
    }

    private fun squeezeBlock() {
      keccakF1600(state)
      for (i in 0 until rateBytes / 8) {
        storeLe64(state[i], buf, i * 8)
      }
      bufPos = 0
    }

    fun readBytes(len: Int): ByteArray {
      val out = ByteArray(len)
      var pos = 0
      while (pos < len) {
        if (bufPos >= rateBytes) squeezeBlock()
        val take = minOf(len - pos, rateBytes - bufPos)
        System.arraycopy(buf, bufPos, out, pos, take)
        bufPos += take
        pos += take
      }
      return out
    }
  }

  fun sha3_256(input: ByteArray): ByteArray = sponge(136, 0x06, input, 32)
  fun sha3_512(input: ByteArray): ByteArray = sponge(72, 0x06, input, 64)
  fun shake256(input: ByteArray, outputLen: Int): ByteArray = sponge(136, 0x1F, input, outputLen)
  fun shake128Xof(input: ByteArray): Xof = Xof(168, 0x1F, input)

  private fun loadLe64(b: ByteArray, off: Int): Long {
    var v = 0L
    for (i in 0 until 8) {
      v = v or ((b[off + i].toLong() and 0xFFL) shl (8 * i))
    }
    return v
  }

  private fun storeLe64(v: Long, b: ByteArray, off: Int) {
    var x = v
    for (i in 0 until 8) {
      b[off + i] = (x and 0xFFL).toByte()
      x = x ushr 8
    }
  }
}
