package com.metrolist.android.yume

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.metrolist.android.R

internal val LocalYumeAccent = staticCompositionLocalOf { YumePink }
internal val YumePage = Brush.linearGradient(listOf(Color(0xFF151727), Color(0xFF0B0E19)))
internal val YumeLine = Color(0x18FFFFFF)
internal val YumeToolFill = Brush.linearGradient(listOf(Color(0xFF1E2034), Color(0xFF141727)))
internal val YumeGlass = Color(0x8010121D)

@Composable
internal fun YumeIcon(
    @DrawableRes icon: Int,
    label: String? = null,
    size: Dp = 22.dp,
    color: Color = YumeText,
) {
    Icon(painterResource(icon), label, Modifier.size(size), tint = color)
}

@Composable
internal fun YumeIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = YumeText,
    glass: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .size(44.dp)
            .clip(shape)
            .then(if (glass) Modifier.background(YumeGlass).border(1.dp, YumeLine, shape) else Modifier)
            .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        YumeIcon(icon, label, size = 22.dp, color = if (enabled) color else color.copy(alpha = 0.34f))
    }
}

@Composable
internal fun YumeButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = if (primary) CircleShape else RoundedCornerShape(12.dp)
    Row(
        modifier
            .heightIn(min = 42.dp)
            .clip(shape)
            .background(if (primary) Brush.horizontalGradient(listOf(Color(0xFFD746AC), Color(0xFFB54DC8))) else YumeToolFill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (enabled) YumeText else YumeMuted
        icon?.let { YumeIcon(it, size = 18.dp, color = color) }
        Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun YumeHeading(
    title: String,
    caption: String? = null,
    end: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 17.dp, top = 16.dp, end = 17.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (caption != null) {
                Text(caption.uppercase(), color = LocalYumeAccent.current, fontSize = 10.sp, letterSpacing = 2.sp)
            }
            Text(title, color = YumeText, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp)
        }
        end?.invoke()
    }
}

@Composable
internal fun YumeTabs(
    labels: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val accent = LocalYumeAccent.current
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Box(
                Modifier
                    .heightIn(min = 37.dp)
                    .clip(shape)
                    .then(
                        if (active) {
                            Modifier.background(Brush.linearGradient(listOf(Color(0xFF56314E), Color(0xFF30213B))))
                        } else {
                            Modifier.background(Color(0xFF1A1C2B))
                        },
                    ).selectable(active, role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(label),
                    Modifier.padding(horizontal = 5.dp, vertical = 9.dp),
                    color = if (active) Color.White else YumeMuted,
                    maxLines = 1,
                    fontSize = 12.sp,
                )
                if (active) {
                    Spacer(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .matchParentSize()
                            .padding(top = 35.dp)
                            .background(accent),
                    )
                }
            }
        }
    }
}

@Composable
internal fun YumeInput(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    onSubmit: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 43.dp)
                .background(Color(0xFF111624), shape)
                .border(1.dp, YumeLine, shape),
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
        cursorBrush = SolidColor(LocalYumeAccent.current),
        keyboardOptions = KeyboardOptions(imeAction = if (onSubmit != null) ImeAction.Search else ImeAction.Done),
        keyboardActions = KeyboardActions(onSearch = { onSubmit?.invoke() }),
        decorationBox = { field ->
            Box(Modifier.padding(horizontal = 13.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, color = YumeMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                field()
            }
        },
    )
}

@Composable
internal fun YumeArtwork(
    artwork: Any?,
    modifier: Modifier,
    corner: Dp = 8.dp,
    contentScale: ContentScale = ContentScale.Crop,
    @DrawableRes fallback: Int = R.drawable.yume_cover,
) {
    val shape = RoundedCornerShape(corner)
    val placeholder = painterResource(fallback)
    if (artwork == null) {
        Image(placeholder, null, modifier.clip(shape), contentScale = contentScale)
    } else {
        AsyncImage(
            artwork,
            null,
            modifier.clip(shape).background(Color(0xFF25233E)),
            placeholder = placeholder,
            error = placeholder,
            contentScale = contentScale,
        )
    }
}

@Composable
internal fun YumeRow(
    title: String,
    subtitle: String,
    artwork: Any?,
    onClick: () -> Unit,
    active: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (active) Modifier.background(Color(0x16C16ABC)) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        YumeArtwork(artwork, Modifier.size(49.dp))
        YumeRowText(title, subtitle, Modifier.weight(1f), active)
        trailing?.invoke()
    }
}

@Composable
internal fun YumeRowText(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            title,
            color = if (active) Color(0xFFFF9CDD) else YumeText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Text(subtitle, color = YumeMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun YumeHeart(
    liked: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    YumeIconButton(
        if (liked) R.drawable.yume_icon_heart_filled else R.drawable.yume_icon_heart,
        stringResource(if (liked) R.string.remove_from_favorites else R.string.add_to_favorites),
        onClick,
        color = if (liked) LocalYumeAccent.current else YumeText,
        enabled = enabled,
    )
}

@Composable
internal fun YumeMessage(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 28.dp),
        color = YumeMuted,
        textAlign = TextAlign.Center,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    )
}

@Composable
internal fun YumeDialog(
    title: String,
    onDismiss: () -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .background(Color(0xFF191B2E), shape)
                .border(1.dp, YumeLine, shape)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), color = YumeText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                YumeIconButton(R.drawable.yume_icon_x, stringResource(R.string.close), onDismiss)
            }
            body()
        }
    }
}

@Composable
internal fun YumeSwitch(
    checked: Boolean,
    change: (Boolean) -> Unit,
) {
    Box(
        Modifier
            .size(43.dp, 24.dp)
            .clip(CircleShape)
            .background(if (checked) Color(0xFFD94BA9) else Color(0xFF454156))
            .toggleable(checked, role = Role.Switch, onValueChange = change)
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(18.dp).background(Color.White, CircleShape))
    }
}

@Composable
internal fun YumeSetting(
    title: String,
    description: String = "",
    @DrawableRes icon: Int? = null,
    end: @Composable (() -> Unit)? = null,
) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let { YumeIcon(it) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = YumeText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                if (description.isNotEmpty()) Text(description, color = YumeMuted, fontSize = 11.sp, lineHeight = 16.sp)
            }
            end?.invoke()
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(YumeLine))
    }
}
