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
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var backupRepository: BackupRepository

    /** Outlives the activity's stop so an automatic Drive backup can finish in the background. */
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            ArtiumTheme {
                ArtiumApp(windowWidthSizeClass = windowSizeClass.widthSizeClass)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Google Drive auto backup (if linked and enabled, at most every 6 hours).
        val ctx = applicationContext
        backgroundScope.launch { runCatching { DriveBackupRunner.backupIfDue(ctx, backupRepository) } }
    }
}
