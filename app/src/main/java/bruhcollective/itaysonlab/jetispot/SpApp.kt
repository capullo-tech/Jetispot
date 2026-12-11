package bruhcollective.itaysonlab.jetispot

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.tencent.mmkv.MMKV
import dagger.hilt.android.HiltAndroidApp
import org.slf4j.impl.HandroidLoggerAdapter
import java.io.File

@HiltAndroidApp
class SpApp : Application(), ImageLoaderFactory {
  init {
    HandroidLoggerAdapter.DEBUG = BuildConfig.DEBUG
    HandroidLoggerAdapter.ANDROID_API_LEVEL = Build.VERSION.SDK_INT
    HandroidLoggerAdapter.APP_NAME = "SpApp"
  }

  override fun onCreate() {
    super.onCreate()
    MMKV.initialize(this, "${filesDir.absolutePath}/spa_meta")
  }

  override fun newImageLoader(): ImageLoader {
    return ImageLoader.Builder(this)
      .crossfade(false)
      .respectCacheHeaders(false)
      .memoryCache {
        MemoryCache.Builder(this)
          .maxSizePercent(0.25)
          .build()
      }
      .diskCache {
        DiskCache.Builder()
          .directory(File(cacheDir, "coil_image_cache"))
          .maxSizeBytes(100L * 1024L * 1024L)
          .build()
      }
      .build()
  }
}
