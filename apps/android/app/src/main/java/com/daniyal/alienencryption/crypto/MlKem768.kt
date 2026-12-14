package com.daniyal.alienencryption.crypto

import java.security.SecureRandom

/**
 * Pure-Kotlin NIST FIPS 203 ML-KEM-768 (Kyber768) implementation.
 * Wire-compatible with @noble/post-quantum@0.2.1/ml-kem (ml_kem768):
 * - publicKey (ek): 1184 bytes
 * - secretKey (dk): 2400 bytes
 * - cipherText (c): 1088 bytes
 * - sharedSecret (K): 32 bytes
 */
object MlKem768 {
  private const val N = 256
  private const val K = 3
  private const val Q = 3329
  private const val ETA1 = 2
  private const val ETA2 = 2
  private const val DU = 10
  private const val DV = 4

  const val PUBLIC_KEY_BYTES = 1184
  const val SECRET_KEY_BYTES = 2400
  const val CIPHERTEXT_BYTES = 1088
  const val SHARED_SECRET_BYTES = 32

  data class KeyPair(val publicKey: ByteArray, val secretKey: ByteArray)
  data class Encapsulation(val cipherText: ByteArray, val sharedSecret: ByteArray)

  private val rng = SecureRandom()

  // Precomputed bit-reversed primitive 128th roots of unity mod 3329 (zeta^BitRev7(i) mod q)
  private val ZETAS = IntArray(128).apply {
    var r = 1
    val pows = IntArray(128)
    for (i in 0 until 128) {
      pows[i] = r
      r = (r * 17) % Q
    }
    for (i in 0 until 128) {
      this[i] = pows[bitRev7(i)]
    }
  }

  private fun bitRev7(x: Int): Int {
    var v = x
    var r = 0
    for (i in 0 until 7) {
      r = (r shl 1) or (v and 1)
      v = v ushr 1
    }
    return r
  }

  private fun modQ(x: Int): Int {
    val r = x % Q
    return if (r < 0) r + Q else r
  }

  // Algorithm 9: NTT(f)
  private fun ntt(fIn: IntArray): IntArray {
    val f = fIn.copyOf()
    var i = 1
    var len = 128
    while (len >= 2) {
      var start = 0
      while (start < N) {
        val zeta = ZETAS[i++]
        for (j in start until start + len) {
          val t = (zeta * f[j + len]) % Q
          f[j + len] = modQ(f[j] - t)
          f[j] = modQ(f[j] + t)
        }
        start += 2 * len
      }
      len = len ushr 1
    }
    return f
  }

  // Algorithm 10: NTT^-1(f)
  private fun invNtt(fIn: IntArray): IntArray {
    val f = fIn.copyOf()
    var i = 127
    var len = 2
    while (len <= 128) {
      var start = 0
      while (start < N) {
        val zeta = ZETAS[i--]
        for (j in start until start + len) {
          val t = f[j]
          f[j] = modQ(t + f[j + len])
          f[j + len] = modQ(zeta * (f[j + len] - t))
        }
        start += 2 * len
      }
      len = len shl 1
    }
    for (j in 0 until N) {
      f[j] = (f[j] * 3303) % Q // 128^-1 mod 3329 = 3303
    }
    return f
  }

  // Algorithm 12: BaseCaseMultiply
  private fun baseCaseMultiply(a0: Int, a1: Int, b0: Int, b1: Int, gamma: Int): Pair<Int, Int> {
    val c0 = modQ(a0 * b0 + ((a1 * b1) % Q) * gamma)
    val c1 = modQ(a0 * b1 + a1 * b0)
    return c0 to c1
  }

  // Algorithm 11: MultiplyNTTs
  private fun multiplyNtts(f: IntArray, g: IntArray): IntArray {
    val h = IntArray(N)
    for (i in 0 until 128) {
      val zeta = ZETAS[64 + (i ushr 1)]
      val gamma = if ((i and 1) == 0) zeta else modQ(-zeta)
      val (c0, c1) = baseCaseMultiply(f[2 * i], f[2 * i + 1], g[2 * i], g[2 * i + 1], gamma)
      h[2 * i] = c0
      h[2 * i + 1] = c1
    }
    return h
  }

  private fun addPoly(a: IntArray, b: IntArray): IntArray {
    val r = IntArray(N)
    for (i in 0 until N) r[i] = modQ(a[i] + b[i])
    return r
  }

  private fun subPoly(a: IntArray, b: IntArray): IntArray {
    val r = IntArray(N)
    for (i in 0 until N) r[i] = modQ(a[i] - b[i])
    return r
  }

  // Algorithm 7: SampleNTT (via XOF SHAKE128(rho || j || i))
  private fun sampleNtt(rho: ByteArray, col: Int, row: Int): IntArray {
    val seed = ByteArray(34)
    System.arraycopy(rho, 0, seed, 0, 32)
    seed[32] = col.toByte()
    seed[33] = row.toByte()
    val xof = Keccak.shake128Xof(seed)
    val a = IntArray(N)
    var j = 0
    while (j < N) {
      val c = xof.readBytes(3)
      val b0 = c[0].toInt() and 0xFF
      val b1 = c[1].toInt() and 0xFF
      val b2 = c[2].toInt() and 0xFF
      val d1 = b0 + 256 * (b1 and 0x0F)
      val d2 = (b1 ushr 4) + 16 * b2
      if (d1 < Q) a[j++] = d1
      if (d2 < Q && j < N) a[j++] = d2
    }
    return a
  }

  // Algorithm 8: SamplePolyCBD_eta (eta = 2 for ML-KEM-768)
  private fun samplePolyCbd(sigma: ByteArray, nByte: Int, eta: Int): IntArray {
    val prfIn = ByteArray(33)
    System.arraycopy(sigma, 0, prfIn, 0, 32)
    prfIn[32] = nByte.toByte()
    val b = Keccak.shake256(prfIn, 64 * eta)
    val f = IntArray(N)
    for (i in 0 until N) {
      var x = 0
      var y = 0
      for (j in 0 until eta) {
        val bitIdxX = 2 * i * eta + j
        val bitIdxY = 2 * i * eta + eta + j
        x += (b[bitIdxX ushr 3].toInt() ushr (bitIdxX and 7)) and 1
        y += (b[bitIdxY ushr 3].toInt() ushr (bitIdxY and 7)) and 1
      }
      f[i] = modQ(x - y)
    }
    return f
  }

  // Compress_d(x) = round((2^d / q) * x) mod 2^d
  private fun compress(x: Int, d: Int): Int {
    val num = (x.toLong() shl d) + (Q / 2)
    return ((num / Q) and ((1L shl d) - 1)).toInt()
  }

  // Decompress_d(y) = round((q / 2^d) * y)
  private fun decompress(y: Int, d: Int): Int {
    val num = (y.toLong() * Q) + (1L shl (d - 1))
    return (num ushr d).toInt()
  }

  // Algorithm 5: ByteEncode_d
  private fun byteEncode(f: IntArray, d: Int): ByteArray {
    val out = ByteArray(32 * d)
    var bitPos = 0
    for (i in 0 until N) {
      var a = f[i]
      for (j in 0 until d) {
        if ((a and 1) != 0) {
          out[bitPos ushr 3] = (out[bitPos ushr 3].toInt() or (1 shl (bitPos and 7))).toByte()
        }
        a = a ushr 1
        bitPos++
      }
    }
    return out
  }

  // Algorithm 6: ByteDecode_d
  private fun byteDecode(b: ByteArray, offset: Int, d: Int, validateModQ: Boolean = false): IntArray {
    val f = IntArray(N)
    val mod = if (d == 12) Q else (1 shl d)
    var bitPos = 0
    for (i in 0 until N) {
      var v = 0
      for (j in 0 until d) {
        val bit = (b[offset + (bitPos ushr 3)].toInt() ushr (bitPos and 7)) and 1
        v = v or (bit shl j)
        bitPos++
      }
      if (validateModQ && v >= Q) {
        throw IllegalArgumentException("Invalid ML-KEM encoding: coefficient >= q")
      }
      f[i] = v % mod
    }
    return f
  }

  private fun compressVec(v: Array<IntArray>, d: Int): ByteArray {
    val chunk = 32 * d
    val out = ByteArray(K * chunk)
    for (i in 0 until K) {
      val c = IntArray(N) { j -> compress(v[i][j], d) }
      System.arraycopy(byteEncode(c, d), 0, out, i * chunk, chunk)
    }
    return out
  }

  private fun decompressVec(b: ByteArray, offset: Int, d: Int): Array<IntArray> {
    val chunk = 32 * d
    return Array(K) { i ->
      val dec = byteDecode(b, offset + i * chunk, d)
      IntArray(N) { j -> decompress(dec[j], d) }
    }
  }

  // K-PKE.KeyGen (Algorithm 13)
  private fun kpkeKeyGen(dSeed: ByteArray): Pair<ByteArray, ByteArray> {
    val gIn = ByteArray(33)
    System.arraycopy(dSeed, 0, gIn, 0, 32)
    gIn[32] = K.toByte()
    val g = Keccak.sha3_512(gIn)
    val rho = g.copyOfRange(0, 32)
    val sigma = g.copyOfRange(32, 64)

    var n = 0
    val aHat = Array(K) { i -> Array(K) { j -> sampleNtt(rho, j, i) } }
    val s = Array(K) { samplePolyCbd(sigma, n++, ETA1) }
    val e = Array(K) { samplePolyCbd(sigma, n++, ETA1) }

    val sHat = Array(K) { i -> ntt(s[i]) }
    val eHat = Array(K) { i -> ntt(e[i]) }

    val tHat = Array(K) { i ->
      var acc = IntArray(N)
      for (j in 0 until K) {
        acc = addPoly(acc, multiplyNtts(aHat[i][j], sHat[j]))
      }
      addPoly(acc, eHat[i])
    }

    val ekPke = ByteArray(384 * K + 32)
    for (i in 0 until K) {
      System.arraycopy(byteEncode(tHat[i], 12), 0, ekPke, i * 384, 384)
    }
    System.arraycopy(rho, 0, ekPke, 384 * K, 32)

    val dkPke = ByteArray(384 * K)
    for (i in 0 until K) {
      System.arraycopy(byteEncode(sHat[i], 12), 0, dkPke, i * 384, 384)
    }
    return ekPke to dkPke
  }

  // K-PKE.Encrypt (Algorithm 14)
  private fun kpkeEncrypt(ekPke: ByteArray, m: ByteArray, rSeed: ByteArray): ByteArray {
    val tHat = Array(K) { i -> byteDecode(ekPke, i * 384, 12, validateModQ = true) }
    val rho = ekPke.copyOfRange(384 * K, 384 * K + 32)

    var n = 0
    val aHatT = Array(K) { i -> Array(K) { j -> sampleNtt(rho, i, j) } }
    val y = Array(K) { samplePolyCbd(rSeed, n++, ETA1) }
    val e1 = Array(K) { samplePolyCbd(rSeed, n++, ETA2) }
    val e2 = samplePolyCbd(rSeed, n++, ETA2)

    val yHat = Array(K) { i -> ntt(y[i]) }

    val u = Array(K) { i ->
      var acc = IntArray(N)
      for (j in 0 until K) {
        acc = addPoly(acc, multiplyNtts(aHatT[i][j], yHat[j]))
      }
      addPoly(invNtt(acc), e1[i])
    }

    val muDec = byteDecode(m, 0, 1)
    val mu = IntArray(N) { i -> decompress(muDec[i], 1) }

    var vAcc = IntArray(N)
    for (i in 0 until K) {
      vAcc = addPoly(vAcc, multiplyNtts(tHat[i], yHat[i]))
    }
    val v = addPoly(addPoly(invNtt(vAcc), e2), mu)

    val c1 = compressVec(u, DU)
    val c2 = byteEncode(IntArray(N) { i -> compress(v[i], DV) }, DV)
    return AlienCodec.cat(c1, c2)
  }

  // K-PKE.Decrypt (Algorithm 15)
  private fun kpkeDecrypt(dkPke: ByteArray, c: ByteArray): ByteArray {
    val c1Len = 32 * DU * K
    val u = decompressVec(c, 0, DU)
    val vDec = byteDecode(c, c1Len, DV)
    val v = IntArray(N) { i -> decompress(vDec[i], DV) }
    val sHat = Array(K) { i -> byteDecode(dkPke, i * 384, 12) }

    var acc = IntArray(N)
    for (i in 0 until K) {
      acc = addPoly(acc, multiplyNtts(sHat[i], ntt(u[i])))
    }
    val w = subPoly(v, invNtt(acc))
    val mPoly = IntArray(N) { i -> compress(w[i], 1) }
    return byteEncode(mPoly, 1)
  }

  // ML-KEM.KeyGen (Algorithm 19 / 16)
  fun keygen(seed64: ByteArray? = null): KeyPair {
    val dz = seed64 ?: ByteArray(64).also { rng.nextBytes(it) }
    require(dz.size == 64)
    val d = dz.copyOfRange(0, 32)
    val z = dz.copyOfRange(32, 64)
    val (ek, dkPke) = kpkeKeyGen(d)
    val hEk = Keccak.sha3_256(ek)
    val dk = AlienCodec.cat(dkPke, ek, hEk, z)
    return KeyPair(ek, dk)
  }

  // ML-KEM.Encaps (Algorithm 20 / 17)
  fun encapsulate(ek: ByteArray, m32: ByteArray? = null): Encapsulation {
    require(ek.size == PUBLIC_KEY_BYTES) { "Invalid ML-KEM-768 public key length" }
    val m = m32 ?: ByteArray(32).also { rng.nextBytes(it) }
    require(m.size == 32)
    val hEk = Keccak.sha3_256(ek)
    val kr = Keccak.sha3_512(AlienCodec.cat(m, hEk))
    val kShared = kr.copyOfRange(0, 32)
    val rSeed = kr.copyOfRange(32, 64)
    val c = kpkeEncrypt(ek, m, rSeed)
    return Encapsulation(c, kShared)
  }

  // ML-KEM.Decaps (Algorithm 21 / 18)
  fun decapsulate(c: ByteArray, dk: ByteArray): ByteArray {
    require(c.size == CIPHERTEXT_BYTES) { "Invalid ML-KEM-768 ciphertext length" }
    require(dk.size == SECRET_KEY_BYTES) { "Invalid ML-KEM-768 secret key length" }

    val dkPkeOff = 0
    val ekPkeOff = 384 * K
    val hOff = ekPkeOff + PUBLIC_KEY_BYTES
    val zOff = hOff + 32

    val dkPke = dk.copyOfRange(dkPkeOff, ekPkeOff)
    val ekPke = dk.copyOfRange(ekPkeOff, hOff)
    val h = dk.copyOfRange(hOff, zOff)
    val z = dk.copyOfRange(zOff, zOff + 32)

    val actualH = Keccak.sha3_256(ekPke)
    require(actualH.contentEquals(h)) { "Invalid ML-KEM-768 decapsulation key hash" }

    val mPrime = kpkeDecrypt(dkPke, c)
    val krPrime = Keccak.sha3_512(AlienCodec.cat(mPrime, h))
    val kPrime = krPrime.copyOfRange(0, 32)
    val rPrime = krPrime.copyOfRange(32, 64)

    val kBar = Keccak.shake256(AlienCodec.cat(z, c), 32)
    val cPrime = kpkeEncrypt(ekPke, mPrime, rPrime)

    // Constant-time select between kPrime (if c == cPrime) and kBar
    var diff = 0
    for (i in c.indices) {
      diff = diff or (c[i].toInt() xor cPrime[i].toInt())
    }
    val mask = if (diff == 0) 0xFF else 0x00
    val out = ByteArray(32)
    for (i in 0 until 32) {
      val a = kPrime[i].toInt() and 0xFF
      val b = kBar[i].toInt() and 0xFF
      out[i] = ((b and mask.inv()) or (a and mask)).toByte()
    }
    return out
  }
}
