package com.metrolist.android.yume

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import com.metrolist.android.R
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.BrowseItem
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.utils.cachedArtworkPreview

internal val OnlineInsets = PaddingValues(horizontal = 16.dp)
private val OnlineShape = RoundedCornerShape(16.dp)

internal class OnlineMediaActions(
    val currentId: String?,
    val favorites: Set<String>,
    val open: (YTItem, List<SongItem>) -> Unit,
    val like: (SongItem) -> Unit,
    val menu: (SongItem) -> Unit,
)

internal val YTItem.onlineIcon: Int
    get() =
        when (this) {
            is AlbumItem -> R.drawable.yume_icon_disc
            is ArtistItem -> R.drawable.yume_icon_music
            is PlaylistItem -> R.drawable.yume_icon_list
            is BrowseItem -> R.drawable.yume_icon_grid
            else -> R.drawable.yume_icon_note
        }

internal fun YTItem.onlineSubtitle(): String =
    when (this) {
        is SongItem -> artists.joinToString { it.name }
        is AlbumItem -> listOfNotNull(artists.joinToString { it.name }.takeIf(String::isNotBlank), year).joinToString(" · ")
        is ArtistItem -> subscribers.orEmpty()
        is PlaylistItem -> author ?: songCount.orEmpty()
        is BrowseItem -> subtitle.orEmpty()
        else -> ""
    }

@Composable
internal fun OnlineHeader(
    query: String,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    chips: @Composable () -> Unit,
) {
    Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(OnlineInsets)
                .padding(top = 4.dp)
                .heightIn(min = 44.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                stringResource(R.string.yume_online_name),
                Modifier.semantics { heading() },
                color = YumeText,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        OnlineSearchField(query, onQuery, onSubmit, onClear)
        chips()
    }
}

@Composable
private fun OnlineSearchField(
    query: String,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
) {
    val accent = LocalYumeAccent.current
    val label = stringResource(R.string.yume_online_search_hint)
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(OnlineInsets)
                .clip(OnlineShape)
                .background(YumePanelRaised)
                .border(1.dp, YumeLine, OnlineShape)
                .semantics { contentDescription = label },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = YumeText),
        cursorBrush = SolidColor(accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        decorationBox = { field ->
            Row(
                Modifier.heightIn(min = 50.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (query.isBlank()) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        YumeIcon(R.drawable.yume_icon_search, color = accent)
                    }
                } else {
                    YumeIconButton(R.drawable.yume_icon_search, stringResource(R.string.search), onSubmit, color = accent)
                }
                Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    if (query.isEmpty()) {
                        Text(label, color = YumeMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    field()
                }
                if (query.isNotEmpty()) {
                    YumeIconButton(R.drawable.yume_icon_x, stringResource(R.string.clear_search), onClear, color = YumeMuted)
                } else {
                    Spacer(Modifier.width(10.dp))
                }
            }
        },
    )
}

@Composable
internal fun OnlineChips(
    labels: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val accent = LocalYumeAccent.current
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .padding(OnlineInsets),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            val fill by animateColorAsState(if (active) accent.copy(alpha = .24f) else YumePanelRaised)
            val outline by animateColorAsState(if (active) accent.copy(alpha = .68f) else YumeLine)
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(CircleShape)
                    .background(fill)
                    .border(1.dp, outline, CircleShape)
                    .selectable(active, role = Role.Tab, onClick = { onSelect(index) })
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(label),
                    color = if (active) YumeText else YumeMuted,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
internal fun OnlineSectionTitle(
    title: String,
    icon: Int,
    viewAllLabel: Int = R.string.yume_view_all,
    viewAll: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(OnlineInsets),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        YumeIcon(icon, color = LocalYumeAccent.current, size = 19.dp)
        Text(
            title,
            Modifier.weight(1f).semantics { heading() },
            color = YumeText,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        if (viewAll != null) {
            TextButton(onClick = viewAll, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text(stringResource(viewAllLabel), color = LocalYumeAccent.current)
                YumeIcon(R.drawable.yume_icon_chevron, size = 15.dp, color = YumeMuted)
            }
        }
    }
}

@Composable
internal fun OnlineTile(
    title: String,
    icon: Int,
    modifier: Modifier,
    artwork: Int? = null,
    onClick: () -> Unit,
) {
    val accent = LocalYumeAccent.current
    Box(
        modifier
            .heightIn(min = 106.dp)
            .clip(OnlineShape)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = .16f), YumePanelRaised)))
            .border(1.dp, YumeLine, OnlineShape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        if (artwork != null) {
            OnlineArtwork(artwork, Modifier.matchParentSize(), corner = 0.dp, fallbackIcon = icon)
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(.15f to Color.Transparent, .65f to YumeBackground.copy(alpha = .78f), 1f to YumeBackground),
                ),
            )
        }
        Column(
            Modifier.fillMaxWidth().align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (artwork == null) YumeIcon(icon, size = 25.dp, color = accent)
            Text(title, color = YumeText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun OnlineCarousel(
    title: String,
    icon: Int,
    entries: List<YTItem>,
    actions: OnlineMediaActions,
    viewAll: () -> Unit,
) {
    val queue = remember(entries) { entries.filterIsInstance<SongItem>() }
    val preview =
        remember(entries) {
            entries
                .asSequence()
                .distinctBy(YTItem::id)
                .take(12)
                .toList()
        }
    val titleLines = if (preview.all { it is PlaylistItem }) 3 else 2
    Column {
        OnlineSectionTitle(title, icon, viewAll = viewAll)
        LazyRow(
            contentPadding = OnlineInsets,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(preview, key = YTItem::id, contentType = { it.onlineIcon }) { entry ->
                val isArtist = entry is ArtistItem
                Column(
                    Modifier
                        .width(124.dp)
                        .clip(OnlineShape)
                        .background(YumePanelRaised)
                        .clickable(role = Role.Button) { actions.open(entry, queue) }
                        .padding(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    OnlineArtwork(
                        entry.thumbnail,
                        Modifier.fillMaxWidth().aspectRatio(1f),
                        corner = if (isArtist) 100.dp else 12.dp,
                        fallbackIcon = entry.onlineIcon,
                    )
                    Text(
                        entry.title,
                        color = YumeText,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = titleLines,
                        minLines = titleLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = if (isArtist) stringResource(R.string.artist_type) else entry.onlineSubtitle()
                    if (subtitle.isNotBlank()) {
                        Text(
                            subtitle,
                            color = YumeMuted,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun OnlineTrackPreview(
    title: String,
    icon: Int,
    entries: List<SongItem>,
    actions: OnlineMediaActions,
    viewAll: () -> Unit,
) {
    Column {
        OnlineSectionTitle(title, icon, viewAll = viewAll)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(OnlineInsets)
                .clip(OnlineShape)
                .background(YumePanelRaised)
                .padding(vertical = 3.dp),
        ) {
            entries.take(3).forEach { OnlineResultRow(it, entries, actions) }
        }
    }
}

@Composable
internal fun OnlineResultRow(
    entry: YTItem,
    queue: List<SongItem>,
    actions: OnlineMediaActions,
    modifier: Modifier = Modifier,
) {
    val active = actions.currentId == entry.id
    val accent = LocalYumeAccent.current
    val fill by animateColorAsState(if (active) accent.copy(alpha = .16f) else Color.Transparent)
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(fill)
            .clickable(role = Role.Button) { actions.open(entry, queue) }
            .padding(start = 7.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnlineArtwork(
            entry.thumbnail,
            Modifier.size(50.dp),
            corner = if (entry is ArtistItem) 25.dp else 10.dp,
            fallbackIcon = entry.onlineIcon,
        )
        val subtitle =
            when (entry) {
                is ArtistItem -> entry.onlineSubtitle().ifBlank { stringResource(R.string.artist_type) }
                is AlbumItem -> entry.onlineSubtitle().ifBlank { stringResource(R.string.album_type) }
                is PlaylistItem -> entry.onlineSubtitle().ifBlank { stringResource(R.string.playlist_type) }
                else -> entry.onlineSubtitle()
            }
        YumeRowText(entry.title, subtitle, Modifier.weight(1f), active)
        if (entry is SongItem) {
            YumeHeart(entry.id in actions.favorites, { actions.like(entry) })
            YumeIconButton(
                R.drawable.yume_icon_more,
                stringResource(R.string.more_options_for, entry.title),
                { actions.menu(entry) },
            )
        } else {
            YumeIcon(R.drawable.yume_icon_chevron, size = 16.dp, color = YumeMuted)
        }
    }
}

@Composable
internal fun OnlineArtwork(
    artwork: Any?,
    modifier: Modifier,
    corner: Dp,
    fallbackIcon: Int = R.drawable.yume_icon_note,
) {
    val context = LocalContext.current
    val request =
        remember(context, artwork) {
            artwork?.let {
                val previewKey = (it as? String)?.let { url -> SingletonImageLoader.get(context).cachedArtworkPreview(url)?.first }
                ImageRequest
                    .Builder(context)
                    .data(it)
                    .placeholderMemoryCacheKey(previewKey)
                    .precision(Precision.INEXACT)
                    .crossfade(false)
                    .build()
            }
        }
    Box(modifier.clip(RoundedCornerShape(corner)).background(YumePanelRaised), contentAlignment = Alignment.Center) {
        YumeIcon(fallbackIcon, color = YumeMuted)
        if (request != null) {
            AsyncImage(request, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
internal fun OnlineLoading() {
    Row(
        Modifier.fillMaxWidth().padding(OnlineInsets).heightIn(min = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), color = LocalYumeAccent.current, strokeWidth = 2.dp)
        Text(stringResource(R.string.loading), color = YumeMuted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun OnlineFeedback(
    label: Int,
    retry: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(OnlineInsets)
            .clip(OnlineShape)
            .background(YumePanelRaised),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        YumeMessage(stringResource(label))
        if (retry != null) TextButton(onClick = retry) { Text(stringResource(R.string.retry)) }
    }
}
