package com.sudiplun.notes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The playback surface of the media viewer, standing in for Flutter's
 * `video_player` and `just_audio` widgets.
 *
 * Android embeds ExoPlayer (the `media3` equivalent of `video_player`) with
 * its transport controls. The desktop app opens the file in the system media
 * player instead, because the JVM build ships no media framework.
 */
@Composable
expect fun PlatformMediaPlayer(
    path: String,
    video: Boolean,
    modifier: Modifier = Modifier,
)
