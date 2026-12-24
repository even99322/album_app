package com.even99322.album

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import com.even99322.album.data.DeviceMedia
import com.even99322.album.data.DeviceThumbFetcher
import com.even99322.album.data.DeviceThumbKeyer
import com.even99322.album.data.PhotoStore
import com.even99322.album.stock.StockFeed
import com.even99322.album.ui.GridColumns
import com.even99322.album.update.Updater
import kotlinx.coroutines.MainScope

class AlbumApp : Application(), SingletonImageLoader.Factory {

    val store by lazy { PhotoStore(this) }
    val media by lazy { DeviceMedia(this) }
    val updater by lazy { Updater(this, MainScope()) }
    val lock by lazy { AppLock(this) }
    val stocks by lazy { StockFeed(this) }
    val columns by lazy { GridColumns(this) }

    override fun newImageLoader(context: PlatformContext) = ImageLoader.Builder(context)
        .components {
            add(DeviceThumbKeyer)
            add(DeviceThumbFetcher.Factory(contentResolver))
            add(AnimatedImageDecoder.Factory())
        }
        .build()
}
