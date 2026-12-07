package com.re.music.feature.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.re.music.data.Track
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.LocalSubPageTopInset

/**
 * 文件夹内容页（push 页）：只列这个目录下的曲目。
 *
 * 列表复用曲库的 TrackRow，所以按压缩放、长按操作表、封面都与曲库一致。
 */
@Composable
fun FolderTracksPage(
    folderName: String,
    folderPath: String,
    tracks: List<Track>,
    onBack: () -> Unit,
    onTrackOpen: (Track) -> Unit,
    onTrackLongPress: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = LazyListState()

    ImmersiveSubPage(
        title = folderName,
        subtitle = "${tracks.size} 首 · $folderPath",
        onBack = onBack,
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = LocalSubPageTopInset.current + 4.dp, bottom = 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(tracks, key = { it.id }) { track ->
                TrackRow(
                    track = track,
                    onLongPress = { onTrackLongPress(track) },
                    onClick = { onTrackOpen(track) },
                )
            }
        }
    }
}
