package bruhcollective.itaysonlab.jetispot

import android.app.Application
import android.os.Build
import bruhcollective.itaysonlab.jetispot.core.SpAuthManager
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.tencent.mmkv.MMKV
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.slf4j.impl.HandroidLoggerAdapter
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class SpApp : Application(), ImageLoaderFactory {
  @Inject
  lateinit var authManager: Lazy<SpAuthManager>

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  init {
    HandroidLoggerAdapter.DEBUG = BuildConfig.DEBUG
    HandroidLoggerAdapter.ANDROID_API_LEVEL = Build.VERSION.SDK_INT
    HandroidLoggerAdapter.APP_NAME = "SpApp"
  }

  override fun onCreate() {
    super.onCreate()
    MMKV.initialize(this, "${filesDir.absolutePath}/spa_meta")
    appScope.launch {
      // Pre-initialize Coil's ImageLoader (DiskCache + OkHttpClient) off Main Thread before frame 1.
      runCatching { Coil.imageLoader(this@SpApp) }
    }
    appScope.launch {
      authManager.get().prefetchStoredAuth()
    }
  }

  override fun newImageLoader(): ImageLoader {
    return ImageLoader.Builder(this)
      .crossfade(false)
      .respectCacheHeaders(false)
      .allowHardware(true)
      .allowRgb565(true)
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
