/*
 * Copyright 2021 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package bruhcollective.itaysonlab.jetispot.ui.monet.google.utils

import kotlin.math.pow

/**
 * Color science utilities.
 *
 * Utility methods for color science constants and color space conversions that aren't HCT or CAM16.
 */
object ColorUtils {
  internal val SRGB_TO_XYZ: Array<DoubleArray> = arrayOf(
    doubleArrayOf(0.41233895, 0.35762064, 0.18051042),
    doubleArrayOf(0.2126, 0.7152, 0.0722),
    doubleArrayOf(0.01932141, 0.11916382, 0.95034478),
  )

  internal val XYZ_TO_SRGB: Array<DoubleArray> = arrayOf(
    doubleArrayOf(3.2413774792388685, -1.5376652402851851, -0.49885366846268053),
    doubleArrayOf(-0.9691452513005321, 1.8758853451067872, 0.04156585616912061),
    doubleArrayOf(0.05562093689691305, -0.20395524564742123, 1.0571799111220335),
  )

  internal val WHITE_POINT_D65: DoubleArray = doubleArrayOf(95.047, 100.0, 108.883)

  /** Converts a color from RGB components to ARGB format. */
  fun argbFromRgb(red: Int, green: Int, blue: Int): Int =
    (255 shl 24) or ((red and 255) shl 16) or ((green and 255) shl 8) or (blue and 255)

  /** Converts a color from linear RGB components to ARGB format. */
  fun argbFromLinrgb(linrgb: DoubleArray): Int =
    argbFromRgb(delinearized(linrgb[0]), delinearized(linrgb[1]), delinearized(linrgb[2]))

  /** Returns the alpha component of a color in ARGB format. */
  fun alphaFromArgb(argb: Int): Int = (argb shr 24) and 255

  /** Returns the red component of a color in ARGB format. */
  fun redFromArgb(argb: Int): Int = (argb shr 16) and 255

  /** Returns the green component of a color in ARGB format. */
  fun greenFromArgb(argb: Int): Int = (argb shr 8) and 255

  /** Returns the blue component of a color in ARGB format. */
  fun blueFromArgb(argb: Int): Int = argb and 255

  /** Returns whether a color in ARGB format is opaque. */
  fun isOpaque(argb: Int): Boolean = alphaFromArgb(argb) >= 255

  /** Converts a color from XYZ to ARGB. */
  fun argbFromXyz(x: Double, y: Double, z: Double): Int {
    val matrix = XYZ_TO_SRGB
    val linearR = matrix[0][0] * x + matrix[0][1] * y + matrix[0][2] * z
    val linearG = matrix[1][0] * x + matrix[1][1] * y + matrix[1][2] * z
    val linearB = matrix[2][0] * x + matrix[2][1] * y + matrix[2][2] * z
    return argbFromRgb(delinearized(linearR), delinearized(linearG), delinearized(linearB))
  }

  /** Converts a color from ARGB to XYZ. */
  fun xyzFromArgb(argb: Int): DoubleArray {
    val r = linearized(redFromArgb(argb))
    val g = linearized(greenFromArgb(argb))
    val b = linearized(blueFromArgb(argb))
    return MathUtils.matrixMultiply(doubleArrayOf(r, g, b), SRGB_TO_XYZ)
  }

  /** Converts a color represented in Lab color space into an ARGB integer. */
  fun argbFromLab(l: Double, a: Double, b: Double): Int {
    val whitePoint = WHITE_POINT_D65
    val fy = (l + 16.0) / 116.0
    val fx = a / 500.0 + fy
    val fz = fy - b / 200.0
    val x = labInvf(fx) * whitePoint[0]
    val y = labInvf(fy) * whitePoint[1]
    val z = labInvf(fz) * whitePoint[2]
    return argbFromXyz(x, y, z)
  }

  /** Converts a color from ARGB representation to L*a*b* representation. */
  fun labFromArgb(argb: Int): DoubleArray {
    val linearR = linearized(redFromArgb(argb))
    val linearG = linearized(greenFromArgb(argb))
    val linearB = linearized(blueFromArgb(argb))
    val matrix = SRGB_TO_XYZ
    val x = matrix[0][0] * linearR + matrix[0][1] * linearG + matrix[0][2] * linearB
    val y = matrix[1][0] * linearR + matrix[1][1] * linearG + matrix[1][2] * linearB
    val z = matrix[2][0] * linearR + matrix[2][1] * linearG + matrix[2][2] * linearB
    val whitePoint = WHITE_POINT_D65
    val fx = labF(x / whitePoint[0])
    val fy = labF(y / whitePoint[1])
    val fz = labF(z / whitePoint[2])
    val l = 116.0 * fy - 16.0
    val a = 500.0 * (fx - fy)
    val b = 200.0 * (fy - fz)
    return doubleArrayOf(l, a, b)
  }

  /** Converts an L* value to an ARGB representation. */
  fun argbFromLstar(lstar: Double): Int {
    val component = delinearized(yFromLstar(lstar))
    return argbFromRgb(component, component, component)
  }

  /** Computes the L* value of a color in ARGB representation. */
  fun lstarFromArgb(argb: Int): Double {
    val y = xyzFromArgb(argb)[1]
    return 116.0 * labF(y / 100.0) - 16.0
  }

  /** Converts an L* value to a Y value. */
  fun yFromLstar(lstar: Double): Double = 100.0 * labInvf((lstar + 16.0) / 116.0)

  /** Linearizes an RGB component (0..255 -> 0.0..100.0). */
  fun linearized(rgbComponent: Int): Double {
    val normalized = rgbComponent / 255.0
    return if (normalized <= 0.040449936) {
      normalized / 12.92 * 100.0
    } else {
      ((normalized + 0.055) / 1.055).pow(2.4) * 100.0
    }
  }

  /** Delinearizes an RGB component (0.0..100.0 -> 0..255). */
  fun delinearized(rgbComponent: Double): Int {
    val normalized = rgbComponent / 100.0
    val delinearized = if (normalized <= 0.0031308) {
      normalized * 12.92
    } else {
      1.055 * normalized.pow(1.0 / 2.4) - 0.055
    }
    return MathUtils.clampInt(0, 255, Math.round(delinearized * 255.0).toInt())
  }

  /** Returns the standard white point; white on a sunny day. */
  fun whitePointD65(): DoubleArray = WHITE_POINT_D65

  internal fun labF(t: Double): Double {
    val e = 216.0 / 24389.0
    val kappa = 24389.0 / 27.0
    return if (t > e) t.pow(1.0 / 3.0) else (kappa * t + 16.0) / 116.0
  }

  internal fun labInvf(ft: Double): Double {
    val e = 216.0 / 24389.0
    val kappa = 24389.0 / 27.0
    val ft3 = ft * ft * ft
    return if (ft3 > e) ft3 else (116.0 * ft - 16.0) / kappa
  }
}
