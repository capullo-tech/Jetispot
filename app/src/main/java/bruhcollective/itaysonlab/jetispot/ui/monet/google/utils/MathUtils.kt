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

import kotlin.math.abs

/** Utility methods for mathematical operations. */
object MathUtils {

  /**
   * The signum function.
   *
   * @return 1 if num > 0, -1 if num < 0, and 0 if num = 0
   */
  fun signum(num: Double): Int = when {
    num < 0.0 -> -1
    num == 0.0 -> 0
    else -> 1
  }

  /**
   * The linear interpolation function.
   *
   * @return start if amount = 0 and stop if amount = 1
   */
  fun lerp(start: Double, stop: Double, amount: Double): Double =
    (1.0 - amount) * start + amount * stop

  /**
   * Clamps an integer between two integers.
   *
   * @return input when min <= input <= max, and either min or max otherwise.
   */
  fun clampInt(min: Int, max: Int, input: Int): Int = when {
    input < min -> min
    input > max -> max
    else -> input
  }

  /**
   * Clamps a floating-point number between two floating-point numbers.
   *
   * @return input when min <= input <= max, and either min or max otherwise.
   */
  fun clampDouble(min: Double, max: Double, input: Double): Double = when {
    input < min -> min
    input > max -> max
    else -> input
  }

  /**
   * Sanitizes a degree measure as an integer.
   *
   * @return a degree measure between 0 (inclusive) and 360 (exclusive).
   */
  fun sanitizeDegreesInt(degrees: Int): Int {
    val modded = degrees % 360
    return if (modded < 0) modded + 360 else modded
  }

  /**
   * Sanitizes a degree measure as a floating-point number.
   *
   * @return a degree measure between 0.0 (inclusive) and 360.0 (exclusive).
   */
  fun sanitizeDegreesDouble(degrees: Double): Double {
    val modded = degrees % 360.0
    return if (modded < 0.0) modded + 360.0 else modded
  }

  /**
   * Sign of direction change needed to travel from one angle to another.
   *
   * For angles that are 180 degrees apart from each other, both directions have the same travel
   * distance, so either direction is shortest. The value 1.0 is returned in this case.
   */
  fun rotationDirection(from: Double, to: Double): Double =
    if (sanitizeDegreesDouble(to - from) <= 180.0) 1.0 else -1.0

  /** Distance of two points on a circle, represented using degrees. */
  fun differenceDegrees(a: Double, b: Double): Double =
    180.0 - abs(abs(a - b) - 180.0)

  /** Multiplies a 1x3 row vector with a 3x3 matrix. */
  fun matrixMultiply(row: DoubleArray, matrix: Array<DoubleArray>): DoubleArray = doubleArrayOf(
    row[0] * matrix[0][0] + row[1] * matrix[0][1] + row[2] * matrix[0][2],
    row[0] * matrix[1][0] + row[1] * matrix[1][1] + row[2] * matrix[1][2],
    row[0] * matrix[2][0] + row[1] * matrix[2][1] + row[2] * matrix[2][2],
  )
}
