package bruhcollective.itaysonlab.jetispot

import android.app.Application
import android.os.Build
import com.tencent.mmkv.MMKV
import dagger.hilt.android.HiltAndroidApp
import org.slf4j.impl.HandroidLoggerAdapter

@HiltAndroidApp
class SpApp: Application() {
  init {
    HandroidLoggerAdapter.DEBUG = BuildConfig.DEBUG
    HandroidLoggerAdapter.ANDROID_API_LEVEL = Build.VERSION.SDK_INT
    HandroidLoggerAdapter.APP_NAME = "SpApp"
  }

  override fun onCreate() {
    super.onCreate()
    MMKV.initialize(this, "${filesDir.absolutePath}/spa_meta")
  }
}