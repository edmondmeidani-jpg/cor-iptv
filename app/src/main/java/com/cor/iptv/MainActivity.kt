package com.cor.iptv

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

class CorApplication : android.app.Application(), coil.ImageLoaderFactory {
    private var loader: coil.ImageLoader? = null

    override fun onCreate() {
        super.onCreate()
        Diag.init(this)
        MemoryManager.clearImages = { loader?.memoryCache?.clear() }
        MemoryManager.start(this)
    }

    /** Smart Auto Optimization: when Android is short of memory, drop the cached pictures first. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            MemoryManager.clean("Android low memory (level $level)", severe = level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        }
    }

    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this)
        .okHttpClient(Net.client)
        .memoryCache {
            val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
            val low = am.isLowRamDevice || am.memoryClass <= 128
            coil.memory.MemoryCache.Builder(this).maxSizePercent(if (low) 0.10 else 0.20).build()
        }
        .diskCache { coil.disk.DiskCache.Builder().directory(cacheDir.resolve("img")).maxSizeBytes(150L * 1024 * 1024).build() }
        .crossfade(false)
        .respectCacheHeaders(false)
        .build().also { loader = it }
}

class MainActivity : ComponentActivity() {
    private lateinit var store: Store

    /** Home button while a channel plays: keep watching in a small window (if enabled and supported). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Pip.playerOn && store.pipAuto) Pip.enter(this)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        Pip.active = isInPictureInPictureMode
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        store = Store(applicationContext)
        setContent {
            CorApp(store = store, onExit = { finishAffinity() })
        }
    }
}
