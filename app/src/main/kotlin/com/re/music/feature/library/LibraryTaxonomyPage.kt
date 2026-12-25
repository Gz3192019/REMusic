package com.re.music.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.normalizeAlbums
import com.re.music.data.normalizeArtists
import com.re.music.data.parseProtectedArtistNames
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.SegmentedTabs
import com.re.music.ui.design.SubPageCard
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 第 6.3 口「专辑与歌手」浏览页：专辑按「专辑名 + 专辑艺术家」合并，多人歌手按 `/ ; & 、` 拆分，
 * 页内可直接切换开关与配置保护名（保护名不会写回音频标签，只影响本 App 的浏览分组）。
 */
@Composable
fun LibraryTaxonomyPage(
    tracks: List<Track>,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenAlbum: (key: String, title: String, mergeByAlbumArtist: Boolean) -> Unit,
    onOpenArtist: (name: String, splitEnabled: Boolean, protectedRaw: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    var tab by remember { mutableIntStateOf(0) }
    var mergeByAlbumArtist by remember { mutableStateOf(settings.libraryMergeAlbumArtist) }
    var splitEnabled by remember { mutableStateOf(settings.librarySplitArtists) }
    val protectedField = rememberTextFieldState(settings.libraryArtistProtectedNames)
    val protectedRaw = protectedField.text.toString()

    LaunchedEffect(protectedRaw) {
        if (protectedRaw != settings.libraryArtistProtectedNames) {
            delay(500L)
            settings.libraryArtistProtectedNames = protectedRaw
        }
    }

    val protectedSet = remember(protectedRaw) { parseProtectedArtistNames(protectedRaw) }
    val albums = remember(tracks, mergeByAlbumArtist) { normalizeAlbums(tracks, mergeByAlbumArtist) }
    val artists = remember(tracks, splitEnabled, protectedSet) { normalizeArtists(tracks, splitEnabled, protectedSet) }

    ImmersiveSubPage(
        title = "专辑与歌手",
        onBack = onBack,
        modifier = modifier,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = LocalSubPageTopInset.current, bottom = 32.dp),
        ) {
            item(key = "taxonomy-rules") {
                SubPageCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text("分组规则（只影响本页显示，不改歌曲文件标签）", fontSize = 12.sp, color = colors.primary)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("按「专辑名 + 专辑艺术家」合并专辑", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                                Text("同名同专辑艺术家的歌曲合成一张专辑，即使 MediaStore albumId 不同", fontSize = 11.5.sp, color = colors.onBackgroundVariant)
                            }
                            Switch(
                                checked = mergeByAlbumArtist,
                                onCheckedChange = {
                                    mergeByAlbumArtist = it
                                    settings.libraryMergeAlbumArtist = it
                                },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("拆分多人艺术家标签", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                                Text("按 / ; & 、 分隔后每位歌手都能搜到这首合唱", fontSize = 11.5.sp, color = colors.onBackgroundVariant)
                            }
                            Switch(
                                checked = splitEnabled,
                                onCheckedChange = {
                                    splitEnabled = it
                                    settings.librarySplitArtists = it
                                },
                            )
                        }
                        if (splitEnabled) {
                            TextField(
                                state = protectedField,
                                label = "保护不拆的名字（逗号分隔，如 AC/DC）",
                                useLabelAsPlaceholder = true,
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            )
                        }
                    }
                }
            }

            item(key = "taxonomy-tabs") {
                SegmentedTabs(
                    items = listOf("专辑 · ${albums.size}", "歌手 · ${artists.size}"),
                    selectedIndex = tab,
                    onSelect = { tab = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page, vertical = 4.dp),
                )
            }

            if (tab == 0) {
                if (albums.isEmpty()) {
                    item(key = "albums-empty") {
                        Text("本地曲库还没有可浏览的专辑", fontSize = 13.sp, color = colors.onBackgroundVariant, modifier = Modifier.padding(24.dp))
                    }
                }
                items(albums, key = { it.key }) { album ->
                    SubPageCard(modifier = Modifier.padding(vertical = 3.dp)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenAlbum(album.key, album.title, mergeByAlbumArtist) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(album.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${album.artistLabel} · ${album.tracks.size} 首", fontSize = 12.sp, color = colors.onBackgroundVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                                contentDescription = null,
                                tint = colors.onBackgroundVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            } else {
                if (artists.isEmpty()) {
                    item(key = "artists-empty") {
                        Text("本地曲库还没有可浏览的歌手", fontSize = 13.sp, color = colors.onBackgroundVariant, modifier = Modifier.padding(24.dp))
                    }
                }
                items(artists, key = { it.name }) { artist ->
                    SubPageCard(modifier = Modifier.padding(vertical = 3.dp)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenArtist(artist.name, splitEnabled, protectedRaw) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Profile),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(artist.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${artist.tracks.size} 首歌曲", fontSize = 12.sp, color = colors.onBackgroundVariant)
                            }
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                                contentDescription = null,
                                tint = colors.onBackgroundVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
