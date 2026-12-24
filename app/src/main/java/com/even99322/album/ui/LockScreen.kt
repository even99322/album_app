package com.even99322.album.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.even99322.album.AppLock

@Composable
fun LockScreen(lock: AppLock) {
    val context = LocalContext.current
    var prompting by remember { mutableStateOf(false) }

    fun prompt() {
        if (prompting) return
        prompting = true
        lock.authenticate(context) { prompting = false }
    }

    // 每次回到 App（包括被其他視窗蓋住之後）自動詢問一次。要等視窗取得焦點，太早要求會被系統以「不在前景」拒絕；
    // 使用者取消後不再自動跳出，改由按鈕觸發。
    val focused = LocalWindowInfo.current.isWindowFocused
    var asked by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose { asked = false }
    }
    LaunchedEffect(focused, asked) {
        if (focused && !asked) {
            asked = true
            prompt()
        }
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Outlined.Lock, null, Modifier.size(48.dp), MaterialTheme.colorScheme.primary)
        Text("私密相簿已上鎖", Modifier.padding(vertical = 20.dp), style = MaterialTheme.typography.titleLarge)
        Button(onClick = ::prompt, enabled = !prompting) { Text("解鎖") }
    }
}
