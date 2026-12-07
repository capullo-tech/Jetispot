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

package bruhcollective.itaysonlab.jetispot.ui.monet.google.palettes

import bruhcollective.itaysonlab.jetispot.ui.monet.google.hct.Hct
import bruhcollective.itaysonlab.jetispot.ui.monet.google.hct.HctSolver

/**
 * A convenience class for retrieving colors that are constant in hue and chroma, but vary in tone.
 */
class TonalPalette private constructor(
  internal val hue: Double,
  internal val chroma: Double,
) {
  // Fast unboxed cache for standard HCT tones (0..100); solved ARGB values are always opaque (non-zero).
  private val toneCache = IntArray(101)
  private var overflowCache: MutableMap<Int, Int>? = null

  /**
   * Create an ARGB color with HCT hue and chroma of this palette, and the provided HCT tone.
   *
   * @param tone HCT tone, measured from 0 to 100.
   */
  fun tone(tone: Int): Int {
    if (tone in 0..100) {
      val cached = toneCache[tone]
      if (cached != 0) return cached
      val solved = HctSolver.solveToInt(hue, chroma, tone.toDouble())
      toneCache[tone] = solved
      return solved
    }
    val map = overflowCache ?: HashMap<Int, Int>().also { overflowCache = it }
    return map.getOrPut(tone) { HctSolver.solveToInt(hue, chroma, tone.toDouble()) }
  }

  companion object {
    /** Create tones using the HCT hue and chroma from a color. */
    fun fromInt(argb: Int): TonalPalette {
      val hct = Hct.fromInt(argb)
      return fromHueAndChroma(hct.hue, hct.chroma)
    }

    /** Create tones from a defined HCT hue and chroma. */
    fun fromHueAndChroma(hue: Double, chroma: Double): TonalPalette = TonalPalette(hue, chroma)
  }
}
