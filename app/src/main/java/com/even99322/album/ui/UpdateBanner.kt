package com.even99322.album.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.even99322.album.BuildConfig
import com.even99322.album.update.Updater
import com.even99322.album.update.Updater.State

@Composable
fun UpdateBanner(updater: Updater) {
    val state by updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // 第一次更新時，系統會要求允許本 App 安裝應用程式
    val allowInstall = rememberLauncherForActivityResult(StartActivityForResult()) {
        (updater.state.value as? State.Ready)?.let { if (updater.canInstall()) updater.install(it) }
    }

    when (val s = state) {
        State.Idle -> Unit
        State.Checking -> Banner("正在檢查更新…")
        is State.UpToDate -> if (s.announce) {
            Banner("已是最新版本 ${BuildConfig.VERSION_NAME}") {
                TextButton(onClick = updater::dismiss) { Text("知道了") }
            }
        }
        is State.Available -> Banner(
            "有新版本 ${s.release.version}（${Formatter.formatFileSize(context, s.release.size)}）",
        ) {
            Button(onClick = { updater.download(s.release) }) { Text("下載") }
        }
        is State.Downloading -> Banner("正在下載 ${s.release.version}", progress = s.progress)
        is State.Ready -> Banner(
            "新版本 ${s.release.version} 已下載。安裝時 App 會關閉，完成後再打開即可，相片不受影響。",
        ) {
            Button(
                onClick = {
                    if (updater.canInstall()) {
                        updater.install(s)
                    } else {
                        allowInstall.launch(
                            Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.fromParts("package", BuildConfig.APPLICATION_ID, null),
                            ),
                        )
                    }
                },
            ) { Text("安裝") }
        }
        is State.Installing -> Banner("正在安裝 ${s.release.version}…")
        is State.Failed -> Banner(s.message) {
            TextButton(onClick = updater::dismiss) { Text("知道了") }
        }
    }
}

@Composable
private fun Banner(text: String, progress: Float? = null, action: @Composable (() -> Unit)? = null) = Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            action?.invoke()
        }
        if (progress != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        }
    }
}
