package com.salama.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.salama.tv.ui.theme.Salama

// ----------------------------------------------------------------- tiles

enum class TileKind { MOVIE, SERIES, LIVE, RESUME }

data class Tile(
    val key: String,
    val kind: TileKind,
    val id: Int,
    val title: String,
    val image: String?,
    val rating: Double? = null,
    val year: String? = null,
    val subtitle: String? = null,
    val progress: Float? = null,
    val ref: Any? = null,
)

data class TileRow(
    val key: String,
    val title: String,
    val tiles: List<Tile>,
    val landscape: Boolean = false,
    /** The complete list for "View all", when the row only shows the first few. */
    val more: (() -> List<Tile>)? = null,
) {
    fun allTiles(): List<Tile> = (more?.invoke() ?: tiles).distinctBy { it.key }
}

@Composable
fun PosterCard(
    tile: Tile,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    width: Dp = 124.dp,
) {
    FocusCard(
        onClick = onClick,
        onLongClick = onLongClick,
        onFocused = onFocused,
        focusRequester = focusRequester,
        modifier = modifier.size(width, width * 1.5f),
    ) {
        Box(Modifier.fillMaxSize().background(Salama.Surface)) {
            // Fallback title, hidden once the poster loads on top of it.
            Text(
                tile.title,
                style = MaterialTheme.typography.labelMedium,
                color = Salama.TextMid,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(10.dp),
            )
            if (tile.image != null) {
                AsyncImage(
                    model = tile.image,
                    contentDescription = tile.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            tile.progress?.let { ProgressBar(it, Modifier.align(Alignment.BottomCenter)) }
        }
    }
}

@Composable
fun LandscapeCard(
    tile: Tile,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    width: Dp = 210.dp,
    isLogo: Boolean = tile.kind == TileKind.LIVE,
) {
    FocusCard(
        onClick = onClick,
        onLongClick = onLongClick,
        onFocused = onFocused,
        focusRequester = focusRequester,
        modifier = modifier.size(width, width * 9f / 16f),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(Salama.SurfaceHi, Salama.Surface)))
        ) {
            if (tile.image != null) {
                AsyncImage(
                    model = tile.image,
                    contentDescription = tile.title,
                    contentScale = if (isLogo) ContentScale.Fit else ContentScale.Crop,
                    modifier = if (isLogo) Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 14.dp, bottom = 34.dp) else Modifier.fillMaxSize(),
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
            )
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(tile.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                tile.subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            tile.progress?.let { ProgressBar(it, Modifier.align(Alignment.BottomCenter)) }
        }
    }
}

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 4.dp) {
    Box(modifier.fillMaxWidth().height(height).background(Color.White.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(Salama.Accent))
    }
}

// ----------------------------------------------------------------- buttons

@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    focusRequester: FocusRequester? = null,
    enabled: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val bg = when {
        focused -> Color.White
        primary -> Color.White.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.10f)
    }
    val fg = if (focused) Color.Black else Salama.TextHi
    Row(
        modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** A selectable list row (settings, categories). */
@Composable
fun TvListItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    trailing: String? = null,
    onFocused: () -> Unit = {},
    focusRequester: FocusRequester? = null,
    icon: ImageVector? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
            }
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    focused -> Color.White
                    selected -> Salama.Accent.copy(alpha = 0.22f)
                    else -> Color.Transparent
                }
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = when {
            focused -> Color.Black
            selected -> Salama.TextHi
            else -> Salama.TextMid
        }
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text,
            color = fg,
            fontSize = 14.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(trailing, color = if (focused) Color.DarkGray else Salama.TextLow, fontSize = 12.sp)
        }
    }
}

// ----------------------------------------------------------------- text input

/**
 * TV-safe text field: D-pad focus lands on the box; pressing OK starts editing and opens
 * the keyboard. This stops the keyboard popping up every time you scroll past a field.
 */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    focusRequester: FocusRequester = remember { FocusRequester() },
    startEditing: Boolean = false,
) {
    var editing by remember { mutableStateOf(startEditing) }
    var focused by remember { mutableStateOf(false) }
    val inner = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(10.dp)

    LaunchedEffect(editing) {
        if (editing) {
            runCatching { inner.requestFocus() }
            keyboard?.show()
        }
    }

    fun finish() {
        editing = false
        keyboard?.hide()
        runCatching { focusRequester.requestFocus() }
        onImeAction()
    }

    Box(
        modifier
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.hasFocus }
            .clip(shape)
            .background(if (focused) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.07f))
            .then(if (focused) Modifier.border(2.dp, Color.White, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null) { editing = true }
            .padding(horizontal = 18.dp, vertical = 13.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Salama.TextHi, fontSize = 16.sp),
            cursorBrush = SolidColor(Salama.AccentHi),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
            keyboardActions = KeyboardActions(onAny = { finish() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(inner)
                .focusProperties { canFocus = editing }
                .onFocusChanged { if (!it.isFocused && editing) editing = false },
            decorationBox = { field ->
                Box {
                    if (value.isEmpty()) Text(placeholder, color = Salama.TextLow, fontSize = 16.sp)
                    field()
                }
            },
        )
    }
}

// ----------------------------------------------------------------- states

@Composable
fun LoadingOrError(
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    loadingText: String = "Loading your library…",
    emptyText: String = "Nothing here yet",
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when {
                loading -> {
                    CircularProgressIndicator(color = Salama.Accent, strokeWidth = 3.dp, modifier = Modifier.size(40.dp))
                    Text(loadingText, style = MaterialTheme.typography.bodyMedium)
                }
                error != null -> {
                    Text("Couldn't load", style = MaterialTheme.typography.headlineSmall)
                    Text(error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.width(420.dp))
                    val fr = remember { FocusRequester() }
                    TvButton("Try again", onClick = onRetry, primary = true, focusRequester = fr)
                    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
                }
                else -> Text(emptyText, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun MetaLine(
    parts: List<String?>,
    rating: Double?,
    modifier: Modifier = Modifier,
    imdb: com.salama.tv.data.ImdbRating? = null,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (imdb != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "IMDb",
                    color = Color.Black,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.clip(RoundedCornerShape(3.dp)).background(Salama.Gold).padding(horizontal = 5.dp, vertical = 1.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(imdb.rating, color = Salama.TextHi, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            imdb.rottenTomatoes?.let { Text("🍅 $it", color = Salama.TextMid, fontSize = 13.sp) }
        } else if (rating != null && rating > 0) {
            Text("★ ${"%.1f".format(rating)}", color = Salama.Gold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        parts.filterNotNull().filter { it.isNotBlank() }.forEach {
            Text(it, color = Salama.TextMid, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The first card in every row: opens the whole list as a full-screen grid. */
@Composable
fun ViewAllCard(
    landscape: Boolean,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    focusRequester: FocusRequester? = null,
    width: Dp = 86.dp,
) {
    // Slim card at the start of the row, as tall as the cards beside it.
    val size = if (landscape) Modifier.size(width, 210.dp * 9f / 16f) else Modifier.size(width, 124.dp * 1.5f)
    FocusCard(onClick = onClick, onFocused = onFocused, focusRequester = focusRequester, modifier = size) { focused ->
        Box(
            Modifier.fillMaxSize().background(if (focused) Salama.SurfaceHi else Salama.Surface),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).background(if (focused) Color.White else Color.White.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("→", color = if (focused) Color.Black else Salama.TextHi, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                Text("View\nall", color = Salama.TextHi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
    }
}

fun formatDuration(secs: Int?): String? {
    if (secs == null || secs <= 0) return null
    val h = secs / 3600
    val m = (secs % 3600) / 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}
