package com.re.music.feature.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.re.music.data.Track
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.LocalSubPageTopInset

/**
 * 文件夹内容页（push 页）：只列这个目录下的曲目。
 *
 * 列表复用曲库的 TrackRow，所以按压缩放、长按操作表、封面都与曲库一致；
 * 顶栏右上角提供 Megurine 同款排序气泡（字段 + 倒序），点歌按当前排序后的顺序入播放队列。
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
    onTrackOpenInList: ((track: Track, ordered: List<Track>) -> Unit)? = null,
) {
    val listState = LazyListState()
    var sortMode by remember(folderPath) { mutableIntStateOf(TrackSortModel.MODE_TITLE) }
    var sortDescending by remember(folderPath) { mutableStateOf(false) }
    val sortBubbleState = rememberTrackSortBubbleState()
    val ordered = remember(tracks, sortMode, sortDescending) {
        TrackSortModel.sortTracks(tracks, sortMode, sortDescending).first
    }

    ImmersiveSubPage(
        title = folderName,
        onBack = onBack,
        modifier = modifier,
        overlay = {
            TrackSortBubbleMenu(
                state = sortBubbleState,
                sortMode = sortMode,
                sortDescending = sortDescending,
                onSelectMode = { mode ->
                    sortMode = mode
                    sortDescending = TrackSortModel.defaultDescending(mode)
                },
                onToggleDescending = { sortDescending = !sortDescending },
            )
        },
        actions = {
            TrackSortBubbleButton(sortBubbleState)
        },
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = LocalSubPageTopInset.current + 4.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(ordered, key = { it.id }) { track ->
                TrackRow(
                    track = track,
                    onLongPress = { onTrackLongPress(track) },
                    onClick = {
                        if (onTrackOpenInList != null) onTrackOpenInList(track, ordered)
                        else onTrackOpen(track)
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}
