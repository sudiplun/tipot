package com.sudiplun.notes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.fileNotAvailableYet
import com.sudiplun.notes.resources.playPauseTooltip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.awt.Desktop
import java.io.File

/**
 * The desktop app has no embedded media framework, so this hands the file to
 * the system player (`xdg-open`, the same handler as the document opener).
 */
@Composable
actual fun PlatformMediaPlayer(
    path: String,
    video: Boolean,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    var failed by remember(path) { mutableStateOf(false) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Button(
                onClick = {
                    scope.launch {
                        failed = !withContext(Dispatchers.IO) {
                            runCatching {
                                Desktop.getDesktop().open(File(path))
                            }.isSuccess
                        }
                    }
                },
            ) {
                Text(stringResource(Res.string.playPauseTooltip))
            }
            if (failed) {
                Text(
                    stringResource(Res.string.fileNotAvailableYet),
                    color = Color.White,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}
