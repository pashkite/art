package com.pashkite.artium

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import com.pashkite.artium.ui.ArtiumApp
import com.pashkite.artium.ui.theme.ArtiumTheme
import com.pashkite.artium.core.model.repository.BackupRepository
import com.pashkite.artium.feature.settings.DriveBackupRunner
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.pashkite.artium.core.model.ThemeMode
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.repository.SettingsRepository
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var backupRepository: BackupRepository

    /** Outlives the activity's stop so an automatic Drive backup can finish in the background. */
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val settings by settingsRepository.settings.collectAsState(initial = UserSettings())
            // The theme setting is applied app-wide (it was stored but never used before).
            val dark = when (settings.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            ArtiumTheme(darkTheme = dark) {
                ArtiumApp(windowWidthSizeClass = windowSizeClass.widthSizeClass)
                CrashNotice()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Google Drive auto backup (if linked and enabled, at most every 6 hours).
        val ctx = applicationContext
        backgroundScope.launch { runCatching { DriveBackupRunner.backupIfDue(ctx, backupRepository) } }
    }

    /** After a crash: say so, reassure about saved work, and let the user share the record if they want. */
    @androidx.compose.runtime.Composable
    private fun CrashNotice() {
        var report by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(CrashLog.pending(this)) }
        val text = report ?: return
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                CrashLog.clear(this)
                report = null
            },
            title = { androidx.compose.material3.Text("지난번에 앱이 갑자기 종료됐어요") },
            text = {
                androidx.compose.material3.Text(
                    "불편을 드려 죄송해요. 그리던 그림은 자동 저장본에서 이어서 열 수 있어요.\n\n" +
                        "오류 기록은 이 기기에만 있어요. 원하시면 '기록 보내기'로 개발자에게 직접 전달할 수 있어요 " +
                        "(앱 버전·안드로이드 버전·기기 모델·오류 위치만 들어 있고, 그림이나 개인 정보는 없어요).",
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    CrashLog.clear(this)
                    report = null
                }) { androidx.compose.material3.Text("확인") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_SUBJECT, "Artium 오류 기록")
                        putExtra(android.content.Intent.EXTRA_TEXT, text)
                    }
                    runCatching { startActivity(android.content.Intent.createChooser(send, "오류 기록 보내기")) }
                    CrashLog.clear(this)
                    report = null
                }) { androidx.compose.material3.Text("기록 보내기") }
            },
        )
    }
}
