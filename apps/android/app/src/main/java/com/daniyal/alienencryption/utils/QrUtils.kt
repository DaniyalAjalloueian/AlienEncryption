package com.daniyal.alienencryption.utils

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

object QrUtils {
  fun generateQrBitmap(content: String, sizePx: Int = 960): Bitmap {
    val hints =
      mapOf(
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
        EncodeHintType.MARGIN to 4,
      )
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val w = matrix.width
    val h = matrix.height
    val pixels = IntArray(w * h)
    for (y in 0 until h) {
      val rowOffset = y * w
      for (x in 0 until w) {
        pixels[rowOffset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
      }
    }
    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
      setPixels(pixels, 0, w, 0, 0, w, h)
    }
  }

  fun decodeFromBitmap(bitmap: Bitmap): String? {
    val opaque = ensureOpaqueWhite(bitmap)
    decodeBitmapDirect(opaque)?.let { return it }

    val maxDim = maxOf(opaque.width, opaque.height)
    if (maxDim > 1400) {
      val scale = 1400f / maxDim.toFloat()
      val sw = (opaque.width * scale).toInt().coerceAtLeast(1)
      val sh = (opaque.height * scale).toInt().coerceAtLeast(1)
      val scaled = Bitmap.createScaledBitmap(opaque, sw, sh, true)
      decodeBitmapDirect(scaled)?.let { return it }
    }
    return null
  }

  private fun ensureOpaqueWhite(src: Bitmap): Bitmap {
    if (!src.hasAlpha() && src.config == Bitmap.Config.ARGB_8888) return src
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(Color.WHITE)
    canvas.drawBitmap(src, 0f, 0f, null)
    return out
  }

  private fun decodeBitmapDirect(bitmap: Bitmap): String? {
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    return decodeLuminance(RGBLuminanceSource(w, h, pixels))
  }

  fun decodeFromYuv(
    yuvBytes: ByteArray,
    width: Int,
    height: Int,
    rotationDegrees: Int,
  ): String? {
    val direct = PlanarYUVLuminanceSource(yuvBytes, width, height, 0, 0, width, height, false)
    decodeLuminance(direct)?.let { return it }

    if (rotationDegrees != 0) {
      val rotated =
        when (rotationDegrees) {
          90 -> rotateYuv90(yuvBytes, width, height) to (height to width)
          180 -> rotateYuv180(yuvBytes, width, height) to (width to height)
          270 -> rotateYuv270(yuvBytes, width, height) to (height to width)
          else -> null
        }
      if (rotated != null) {
        val (data, dims) = rotated
        val rotSource =
          PlanarYUVLuminanceSource(data, dims.first, dims.second, 0, 0, dims.first, dims.second, false)
        return decodeLuminance(rotSource)
      }
    }
    return null
  }

  private fun decodeLuminance(source: LuminanceSource): String? {
    val hints =
      mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.ALSO_INVERTED to true,
      )
    val reader = QRCodeReader()
    val candidates =
      listOf(
        { BinaryBitmap(HybridBinarizer(source)) },
        { BinaryBitmap(GlobalHistogramBinarizer(source)) },
        { BinaryBitmap(HybridBinarizer(source.invert())) },
        { BinaryBitmap(GlobalHistogramBinarizer(source.invert())) },
      )
    for (makeBitmap in candidates) {
      try {
        reader.reset()
        val result = reader.decode(makeBitmap(), hints)
        if (!result.text.isNullOrEmpty()) return result.text
      } catch (_: Exception) {
        // Try next binarizer / polarity
      }
    }
    return null
  }

  private fun rotateYuv90(data: ByteArray, w: Int, h: Int): ByteArray {
    val out = ByteArray(w * h)
    var i = 0
    for (x in 0 until w) {
      for (y in h - 1 downTo 0) {
        out[i++] = data[y * w + x]
      }
    }
    return out
  }

  private fun rotateYuv180(data: ByteArray, w: Int, h: Int): ByteArray {
    val out = ByteArray(w * h)
    for (i in 0 until w * h) {
      out[i] = data[w * h - 1 - i]
    }
    return out
  }

  private fun rotateYuv270(data: ByteArray, w: Int, h: Int): ByteArray {
    val out = ByteArray(w * h)
    var i = 0
    for (x in w - 1 downTo 0) {
      for (y in 0 until h) {
        out[i++] = data[y * w + x]
      }
    }
    return out
  }
}
