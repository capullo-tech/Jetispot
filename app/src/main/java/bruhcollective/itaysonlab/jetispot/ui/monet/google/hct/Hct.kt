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

package bruhcollective.itaysonlab.jetispot.ui.monet.google.hct

import bruhcollective.itaysonlab.jetispot.ui.monet.google.utils.ColorUtils

/**
 * HCT, hue, chroma, and tone. A color system that provides a perceptually accurate color
 * measurement system that can also accurately render what colors will appear as in different
 * lighting environments.
 */
class Hct private constructor(argb: Int) {
  private var argb: Int = 0
  private var _hue: Double = 0.0
  private var _chroma: Double = 0.0
  private var _tone: Double = 0.0

  /** Hue in HCT (0 <= hue < 360). Setting updates the underlying ARGB color. */
  var hue: Double
    get() = _hue
    set(newHue) {
      setInternalState(HctSolver.solveToInt(newHue, _chroma, _tone))
    }

  /** Chroma in HCT. Setting updates the underlying ARGB color. */
  var chroma: Double
    get() = _chroma
    set(newChroma) {
      setInternalState(HctSolver.solveToInt(_hue, newChroma, _tone))
    }

  /** Tone in HCT (0 <= tone <= 100). Setting updates the underlying ARGB color. */
  var tone: Double
    get() = _tone
    set(newTone) {
      setInternalState(HctSolver.solveToInt(_hue, _chroma, newTone))
    }

  init {
    setInternalState(argb)
  }

  fun toInt(): Int = argb

  private fun setInternalState(argb: Int) {
    this.argb = argb
    val cam = Cam16.fromInt(argb)
    _hue = cam.hue
    _chroma = cam.chroma
    _tone = ColorUtils.lstarFromArgb(argb)
  }

  companion object {
    /** Create an HCT color from hue, chroma, and tone in default viewing conditions. */
    fun from(hue: Double, chroma: Double, tone: Double): Hct =
      Hct(HctSolver.solveToInt(hue, chroma, tone))

    /** Create an HCT color from an ARGB integer in default viewing conditions. */
    fun fromInt(argb: Int): Hct = Hct(argb)
  }
}
