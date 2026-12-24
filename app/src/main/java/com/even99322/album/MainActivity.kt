package com.even99322.album

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.even99322.album.ui.AlbumRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 「最近使用的應用程式」畫面不顯示相片內容
        setRecentsScreenshotEnabled(false)
        setContent { AlbumRoot() }
    }

    override fun onStart() {
        super.onStart()
        (application as AlbumApp).updater.checkOnOpen()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) (application as AlbumApp).lock.close()
    }
}
