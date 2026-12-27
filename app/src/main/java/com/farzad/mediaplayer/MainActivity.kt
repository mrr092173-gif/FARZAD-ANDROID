
package com.farzad.mediaplayer

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import java.util.Locale

private data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val uri: Uri
)

private data class PlayerSettings(
    val dark: Boolean = true,
    val colorMode: String = "GREEN",
    val customColor: String = "#20D887",
    val buttonStyle: String = "ROUNDED",
    val font: String = "SANS",
    val fontSize: Int = 14,
    val visualizer: String = "BARS",
    val visualizerEnabled: Boolean = true,
    val barCount: Int = 42,
    val barThickness: Int = 4,
    val iconMode: String = "NOTE",
    val seekStep: Int = 10
)

private object SettingsStore {

    private const val PREFS = "farzad_player_settings"

    fun load(context: Context): PlayerSettings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        return PlayerSettings(
            dark = p.getBoolean("dark", true),
            colorMode = p.getString("colorMode", "GREEN") ?: "GREEN",
            customColor = p.getString("customColor", "#20D887") ?: "#20D887",
            buttonStyle = p.getString("buttonStyle", "ROUNDED") ?: "ROUNDED",
            font = p.getString("font", "SANS") ?: "SANS",
            fontSize = p.getInt("fontSize", 14),
            visualizer = p.getString("visualizer", "BARS") ?: "BARS",
            visualizerEnabled = p.getBoolean("visualizerEnabled", true),
            barCount = p.getInt("barCount", 42),
            barThickness = p.getInt("barThickness", 4),
            iconMode = p.getString("iconMode", "NOTE") ?: "NOTE",
            seekStep = p.getInt("seekStep", 10)
        )
    }

    fun save(context: Context, settings: PlayerSettings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("dark", settings.dark)
            .putString("colorMode", settings.colorMode)
            .putString("customColor", settings.customColor)
            .putString("buttonStyle", settings.buttonStyle)
            .putString("font", settings.font)
            .putInt("fontSize", settings.fontSize)
            .putString("visualizer", settings.visualizer)
            .putBoolean("visualizerEnabled", settings.visualizerEnabled)
            .putInt("barCount", settings.barCount)
            .putInt("barThickness", settings.barThickness)
            .putString("iconMode", settings.iconMode)
            .putInt("seekStep", settings.seekStep)
            .apply()
    }

    fun reset(context: Context): PlayerSettings {
        val defaults = PlayerSettings()
        save(context, defaults)
        return defaults
    }
}

class MainActivity : ComponentActivity() {

    private lateinit var player: ExoPlayer

    var playerError by mutableStateOf("")
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        player = ExoPlayer.Builder(this).build()

        player.addListener(object : Player.Listener {

            override fun onPlayerError(error: PlaybackException) {
                playerError = "خطای پخش: ${error.errorCodeName}"
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    playerError = ""
                }
            }
        })

        setContent {
            MaterialTheme {
                FarzadPlayerScreen(
                    context = this,
                    player = player,
                    playerError = playerError,
                    onClearError = { playerError = "" }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::player.isInitialized) {
            player.release()
        }
    }
}

@Composable
private fun FarzadPlayerScreen(
    context: Context,
    player: ExoPlayer,
    playerError: String,
    onClearError: () -> Unit
) {
    var tracks by remember { mutableStateOf(emptyList<Track>()) }
    var selectedTrack by remember { mutableIntStateOf(-1) }
    var favorites by remember { mutableStateOf(setOf<Long>()) }
    var showFavorites by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }

    var settings by remember {
        mutableStateOf(SettingsStore.load(context))
    }

    var showSettings by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var isPlaying by remember { mutableStateOf(false) }
    var permissionGranted by remember { mutableStateOf(false) }

    fun updateSettings(newSettings: PlayerSettings) {
        settings = newSettings
        SettingsStore.save(context, newSettings)
    }

    fun loadTracks() {
        val result = mutableListOf<Track>()

        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST
        )

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"

        context.contentResolver.query(
            collection,
            projection,
            selection,
            null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        )?.use { cursor ->

            val idColumn = cursor.getColumnIndexOrThrow(
                MediaStore.Audio.Media._ID
            )

            val titleColumn = cursor.getColumnIndexOrThrow(
                MediaStore.Audio.Media.TITLE
            )

            val artistColumn = cursor.getColumnIndexOrThrow(
                MediaStore.Audio.Media.ARTIST
            )

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)

                val title = cursor.getString(titleColumn)
                    ?: "Unknown Title"

                val artist = cursor.getString(artistColumn)
                    ?: "Unknown Artist"

                val uri = ContentUris.withAppendedId(
                    collection,
                    id
                )

                result.add(
                    Track(
                        id = id,
                        title = title,
                        artist = artist,
                        uri = uri
                    )
                )
            }
        }

        tracks = result
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        if (granted) loadTracks()
    }

    LaunchedEffect(Unit) {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        permissionGranted =
            ContextCompat.checkSelfPermission(
                context,
                permission
            ) == PackageManager.PERMISSION_GRANTED

        if (permissionGranted) {
            loadTracks()
        } else {
            permissionLauncher.launch(permission)
        }
    }

    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.takeIf { it > 0 } ?: 0L
            isPlaying = player.isPlaying
            delay(300)
        }
    }

    fun playTrack(index: Int) {
        if (index !in tracks.indices) return

        selectedTrack = index
        onClearError()

        player.stop()
        player.clearMediaItems()

        player.setMediaItem(
            MediaItem.fromUri(tracks[index].uri)
        )

        player.prepare()
        player.play()
    }

    fun togglePlayback() {
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.mediaItemCount == 0 && tracks.isNotEmpty()) {
                playTrack(
                    if (selectedTrack >= 0) selectedTrack else 0
                )
            } else {
                player.play()
            }
        }
    }

    fun nextTrack() {
        if (tracks.isEmpty()) return

        val next = if (selectedTrack < tracks.lastIndex) {
            selectedTrack + 1
        } else {
            0
        }

        playTrack(next)
    }

    fun previousTrack() {
        if (tracks.isEmpty()) return

        val previous = if (selectedTrack > 0) {
            selectedTrack - 1
        } else {
            tracks.lastIndex
        }

        playTrack(previous)
    }

    val filteredTracks = tracks.filter { track ->
        val matchesSearch =
            track.title.contains(searchText, ignoreCase = true) ||
            track.artist.contains(searchText, ignoreCase = true)

        val matchesFavorites =
            !showFavorites || favorites.contains(track.id)

        matchesSearch && matchesFavorites
    }

    val accent = when (settings.colorMode) {
        "BLUE" -> Color(0xFF2196F3)
        "RED" -> Color(0xFFF44336)
        "CUSTOM" -> parseHexColor(settings.customColor)
        else -> Color(0xFF20D887)
    }

    val backgroundColor = if (settings.dark) {
        Color(0xFF101216)
    } else {
        Color(0xFFF3F5F7)
    }

    val surfaceColor = if (settings.dark) {
        Color(0xFF1B1F25)
    } else {
        Color.White
    }

    val mainTextColor = if (settings.dark) {
        Color.White
    } else {
        Color(0xFF20242A)
    }

    val secondaryTextColor = if (settings.dark) {
        Color(0xFFADB5C0)
    } else {
        Color(0xFF69717D)
    }

    val fontFamily = when (settings.font) {
        "SERIF" -> FontFamily.Serif
        "MONO" -> FontFamily.Monospace
        else -> FontFamily.SansSerif
    }

    CompositionLocalProvider(
        LocalContentColor provides mainTextColor
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundColor)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                // HEADER

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "亗 FARZAD",
                            color = accent,
                            fontSize = 25.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = fontFamily
                        )

                        Text(
                            text = "MEDIA PLAYER",
                            color = secondaryTextColor,
                            fontSize = 11.sp,
                            letterSpacing = 3.sp
                        )
                    }

                    PlayerButton(
                        text = "⚙",
                        accent = accent,
                        style = settings.buttonStyle,
                        onClick = { showSettings = true }
                    )
                }

                Spacer(Modifier.height(18.dp))

                // NOW PLAYING

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            surfaceColor,
                            RoundedCornerShape(24.dp)
                        )
                        .border(
                            1.dp,
                            accent.copy(alpha = 0.25f),
                            RoundedCornerShape(24.dp)
                        )
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "NOW PLAYING",
                        color = accent,
                        fontSize = 11.sp,
                        letterSpacing = 3.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(Modifier.height(18.dp))

                    Box(
                        modifier = Modifier
                            .size(145.dp)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        accent.copy(alpha = 0.9f),
                                        accent.copy(alpha = 0.25f),
                                        surfaceColor
                                    )
                                ),
                                RoundedCornerShape(28.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when (settings.iconMode) {
                                "DISC" -> "💿"
                                "BARS" -> "▥"
                                "WAVE" -> "〰"
                                else -> "♫"
                            },
                            fontSize = 65.sp,
                            color = Color.White
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    Text(
                        text = tracks.getOrNull(selectedTrack)?.title
                            ?: "هنوز آهنگی انتخاب نشده",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )

                    Text(
                        text = tracks.getOrNull(selectedTrack)?.artist
                            ?: "FARZAD MEDIA PLAYER",
                        color = secondaryTextColor,
                        fontSize = 13.sp
                    )

                    Spacer(Modifier.height(16.dp))

                    if (settings.visualizerEnabled) {
                        FarzadVisualizer(
                            accent = accent,
                            mode = settings.visualizer,
                            count = settings.barCount,
                            thickness = settings.barThickness
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Slider(
                        value = if (duration > 0) {
                            position.toFloat().coerceIn(0f, duration.toFloat())
                        } else 0f,
                        onValueChange = {
                            position = it.toLong()
                        },
                        onValueChangeFinished = {
                            player.seekTo(position)
                        },
                        valueRange = 0f..(duration.coerceAtLeast(1L).toFloat()),
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = secondaryTextColor.copy(alpha = 0.3f)
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatTime(position),
                            color = secondaryTextColor,
                            fontSize = 11.sp
                        )

                        Text(
                            text = formatTime(duration),
                            color = secondaryTextColor,
                            fontSize = 11.sp
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerButton(
                            text = "⏮",
                            accent = accent,
                            style = settings.buttonStyle,
                            onClick = { previousTrack() }
                        )

                        PlayerButton(
                            text = "⏪",
                            accent = accent,
                            style = settings.buttonStyle,
                            onClick = {
                                player.seekTo(
                                    (player.currentPosition -
                                        settings.seekStep * 1000L)
                                        .coerceAtLeast(0L)
                                )
                            }
                        )

                        PlayerButton(
                            text = if (isPlaying) "Ⅱ" else "▶",
                            accent = accent,
                            style = settings.buttonStyle,
                            large = true,
                            onClick = { togglePlayback() }
                        )

                        PlayerButton(
                            text = "⏩",
                            accent = accent,
                            style = settings.buttonStyle,
                            onClick = {
                                val end = player.duration
                                    .takeIf { it > 0 }
                                    ?: Long.MAX_VALUE

                                player.seekTo(
                                    (player.currentPosition +
                                        settings.seekStep * 1000L)
                                        .coerceAtMost(end)
                                )
                            }
                        )

                        PlayerButton(
                            text = "⏭",
                            accent = accent,
                            style = settings.buttonStyle,
                            onClick = { nextTrack() }
                        )
                    }

                    if (playerError.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))

                        Text(
                            text = playerError,
                            color = Color(0xFFFF5252),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))

                // MUSIC LIBRARY HEADER

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "کتابخانه موسیقی",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )

                    Text(
                        text = "${filteredTracks.size} آهنگ",
                        color = accent,
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.height(12.dp))

                // SEARCH

                BasicTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(
                        color = mainTextColor,
                        fontSize = 14.sp
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            surfaceColor,
                            RoundedCornerShape(14.dp)
                        )
                        .padding(16.dp),
                    decorationBox = { innerTextField ->
                        Box {
                            if (searchText.isEmpty()) {
                                Text(
                                    "جستجوی نام آهنگ یا خواننده...",
                                    color = secondaryTextColor
                                )
                            }
                            innerTextField()
                        }
                    }
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterButton(
                        text = "همه آهنگ‌ها",
                        selected = !showFavorites,
                        accent = accent,
                        modifier = Modifier.weight(1f)
                    ) {
                        showFavorites = false
                    }

                    FilterButton(
                        text = "علاقه‌مندی‌ها ♥",
                        selected = showFavorites,
                        accent = accent,
                        modifier = Modifier.weight(1f)
                    ) {
                        showFavorites = true
                    }

                    PlayerButton(
                        text = "↻",
                        accent = accent,
                        style = settings.buttonStyle,
                        onClick = { loadTracks() }
                    )
                }

                Spacer(Modifier.height(12.dp))

                // TRACK LIST

                if (!permissionGranted) {
                    Text(
                        text = "برای نمایش موسیقی‌ها، دسترسی فایل صوتی لازم است.",
                        color = secondaryTextColor
                    )
                } else if (filteredTracks.isEmpty()) {
                    Text(
                        text = if (tracks.isEmpty()) {
                            "هیچ آهنگی پیدا نشد."
                        } else {
                            "موردی پیدا نشد."
                        },
                        color = secondaryTextColor,
                        modifier = Modifier.padding(24.dp)
                    )
                } else {
                    filteredTracks.forEach { track ->
                        val originalIndex = tracks.indexOfFirst {
                            it.id == track.id
                        }

                        TrackRow(
                            track = track,
                            selected = tracks.getOrNull(selectedTrack)?.id == track.id,
                            favorite = favorites.contains(track.id),
                            accent = accent,
                            surface = surfaceColor,
                            secondaryText = secondaryTextColor,
                            onClick = { playTrack(originalIndex) },
                            onFavorite = {
                                favorites = if (favorites.contains(track.id)) {
                                    favorites - track.id
                                } else {
                                    favorites + track.id
                                }
                            }
                        )

                        Spacer(Modifier.height(7.dp))
                    }
                }

                Spacer(Modifier.height(28.dp))

                Text(
                    text = "亗 FARZAD MEDIA PLAYER 亗",
                    color = accent.copy(alpha = 0.7f),
                    fontSize = 11.sp
                )

                Spacer(Modifier.height(15.dp))
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            settings = settings,
            onSettingsChange = { updateSettings(it) },
            onReset = {
                updateSettings(SettingsStore.reset(context))
            },
            onDismiss = { showSettings = false }
        )
    }
}

@Composable
private fun PlayerButton(
    text: String,
    accent: Color,
    style: String,
    onClick: () -> Unit,
    large: Boolean = false
) {
    val shape = when (style) {
        "SQUARE" -> RoundedCornerShape(5.dp)
        else -> RoundedCornerShape(16.dp)
    }

    val background = when (style) {
        "COLORFUL" -> Brush.linearGradient(
            listOf(accent, accent.copy(alpha = 0.55f))
        )
        "NEON" -> Brush.linearGradient(
            listOf(
                accent.copy(alpha = 0.25f),
                Color.Transparent
            )
        )
        else -> Brush.linearGradient(
            listOf(
                accent.copy(alpha = 0.18f),
                accent.copy(alpha = 0.08f)
            )
        )
    }

    Box(
        modifier = Modifier
            .size(
                width = if (large) 64.dp else 46.dp,
                height = if (large) 64.dp else 46.dp
            )
            .background(background, shape)
            .border(
                width = if (style == "NEON") 1.5.dp else 0.8.dp,
                color = accent.copy(alpha = 0.75f),
                shape = shape
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = if (large) 25.sp else 19.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun FilterButton(
    text: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .background(
                if (selected) accent.copy(alpha = 0.2f)
                else Color.Transparent,
                RoundedCornerShape(12.dp)
            )
            .border(
                1.dp,
                if (selected) accent else Color.Gray.copy(alpha = 0.3f),
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) accent else Color.Gray,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun TrackRow(
    track: Track,
    selected: Boolean,
    favorite: Boolean,
    accent: Color,
    surface: Color,
    secondaryText: Color,
    onClick: () -> Unit,
    onFavorite: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) accent.copy(alpha = 0.14f) else surface,
                RoundedCornerShape(15.dp)
            )
            .border(
                1.dp,
                if (selected) accent.copy(alpha = 0.6f)
                else Color.Gray.copy(alpha = 0.12f),
                RoundedCornerShape(15.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Box(
            modifier = Modifier
                .size(42.dp)
                .background(
                    accent.copy(alpha = 0.15f),
                    RoundedCornerShape(12.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (selected) "♫" else "♪",
                color = accent,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = track.title,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = track.artist,
                fontSize = 11.sp,
                color = secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .clickable { onFavorite() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (favorite) "♥" else "♡",
                color = if (favorite) Color(0xFFFF4F75) else secondaryText,
                fontSize = 23.sp
            )
        }
    }
}

@Composable
private fun FarzadVisualizer(
    accent: Color,
    mode: String,
    count: Int,
    thickness: Int
) {
    var frame by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            frame++
            delay(65)
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(75.dp)
    ) {
        val total = count.coerceIn(12, 64)
        val barWidth = thickness.coerceIn(2, 9).dp.toPx()
        val gap = ((size.width - total * barWidth) / (total + 1))
            .coerceAtLeast(1f)

        for (i in 0 until total) {
            val wave = kotlin.math.abs(
                kotlin.math.sin((i + frame * 0.12) * 0.35)
            ).toFloat()

            val wave2 = kotlin.math.abs(
                kotlin.math.cos((i * 0.21 + frame * 0.08))
            ).toFloat()

            val heightFactor = if (mode == "WAVE") {
                0.25f + wave * 0.55f
            } else {
                0.12f + wave * wave2 * 0.88f
            }

            val barHeight = size.height * heightFactor

            val x = gap + i * (barWidth + gap)

            drawRoundRect(
                color = accent.copy(
                    alpha = 0.55f + wave * 0.45f
                ),
                topLeft = Offset(
                    x,
                    (size.height - barHeight) / 2
                ),
                size = Size(
                    barWidth,
                    barHeight
                ),
                cornerRadius = CornerRadius(barWidth)
            )
        }
    }
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60

    return String.format(
        Locale.US,
        "%02d:%02d",
        minutes,
        seconds
    )
}

private fun parseHexColor(hex: String): Color {
    return try {
        Color(AndroidColor.parseColor(hex))
    } catch (_: Exception) {
        Color(0xFF20D887)
    }
}

@Composable
private fun SettingsDialog(
    settings: PlayerSettings,
    onSettingsChange: (PlayerSettings) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var customColorText by remember(settings.customColor) {
        mutableStateOf(settings.customColor)
    }

    val accent = when (settings.colorMode) {
        "BLUE" -> Color(0xFF2196F3)
        "RED" -> Color(0xFFF44336)
        "CUSTOM" -> parseHexColor(settings.customColor)
        "MULTICOLOR" -> Color(0xFFB05CFF)
        "BASS_ROTATE" -> Color(0xFF20D887)
        else -> Color(0xFF20D887)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (settings.dark) {
            Color(0xFF1B1F25)
        } else {
            Color(0xFFF8F9FB)
        },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "⚙ تنظیمات FARZAD",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = "✕",
                    color = Color.Gray,
                    modifier = Modifier
                        .clickable { onDismiss() }
                        .padding(8.dp)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {

                // APPEARANCE

                SettingSection("ظاهر برنامه")

                SettingChoiceRow(
                    title = "حالت نمایش",
                    selected = if (settings.dark) "DARK" else "LIGHT",
                    options = listOf(
                        "DARK" to "تاریک",
                        "LIGHT" to "روشن"
                    ),
                    accent = accent
                ) { value ->
                    onSettingsChange(
                        settings.copy(dark = value == "DARK")
                    )
                }

                Divider(color = Color.Gray.copy(alpha = 0.2f))

                // COLOR MODE

                SettingSection("رنگ و تم")

                SettingChoiceRow(
                    title = "حالت رنگ",
                    selected = settings.colorMode,
                    options = listOf(
                        "GREEN" to "سبز",
                        "BLUE" to "آبی",
                        "RED" to "قرمز",
                        "MULTICOLOR" to "چندرنگ",
                        "BASS_ROTATE" to "چرخش سه‌رنگ با بیس",
                        "CUSTOM" to "دلخواه"
                    ),
                    accent = accent
                ) { value ->
                    onSettingsChange(
                        settings.copy(colorMode = value)
                    )
                }

                if (settings.colorMode == "CUSTOM") {
                    Text(
                        text = "کد رنگ دلخواه (HEX)",
                        fontSize = 13.sp
                    )

                    OutlinedTextField(
                        value = customColorText,
                        onValueChange = { customColorText = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("#RRGGBB") }
                    )

                    SettingActionButton(
                        text = "اعمال رنگ دلخواه",
                        accent = accent
                    ) {
                        val normalized = customColorText.trim()
                        if (
                            normalized.matches(
                                Regex("^#([A-Fa-f0-9]{6})$")
                            )
                        ) {
                            onSettingsChange(
                                settings.copy(customColor = normalized)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf(
                        "#20D887",
                        "#2196F3",
                        "#F44336",
                        "#FF9800",
                        "#9C27B0"
                    ).forEach { colorHex ->
                        val swatch = parseHexColor(colorHex)

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(swatch, CircleShape)
                                .border(
                                    2.dp,
                                    if (settings.customColor == colorHex) {
                                        Color.White
                                    } else {
                                        Color.Transparent
                                    },
                                    CircleShape
                                )
                                .clickable {
                                    customColorText = colorHex
                                    onSettingsChange(
                                        settings.copy(
                                            colorMode = "CUSTOM",
                                            customColor = colorHex
                                        )
                                    )
                                }
                        )
                    }
                }

                Divider(color = Color.Gray.copy(alpha = 0.2f))

                // BUTTON STYLE

                SettingSection("سبک دکمه‌ها")

                SettingChoiceRow(
                    title = "ظاهر دکمه",
                    selected = settings.buttonStyle,
                    options = listOf(
                        "ROUNDED" to "گرد",
                        "SQUARE" to "مربعی",
                        "NEON" to "نئونی",
                        "COLORFUL" to "رنگی"
                    ),
                    accent = accent
                ) { value ->
                    onSettingsChange(
                        settings.copy(buttonStyle = value)
                    )
                }

                Divider(color = Color.Gray.copy(alpha = 0.2f))

                // FONT

                SettingSection("فونت")

                SettingChoiceRow(
                    title = "نوع فونت",
                    selected = settings.font,
                    options = listOf(
                        "SANS" to "معمولی",
                        "SERIF" to "سریف",
                        "MONO" to "تک‌فاصله"
                    ),
                    accent = accent
                ) { value ->
                    onSettingsChange(
                        settings.copy(font = value)
                    )
                }

                Text(
                    text = "اندازه فونت: ${settings.fontSize}",
                    fontSize = 13.sp
                )

                Slider(
                    value = settings.fontSize.toFloat(),
                    onValueChange = {
                        onSettingsChange(
                            settings.copy(fontSize = it.toInt())
                        )
                    },
                    valueRange = 11f..22f,
                    steps = 10,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent
                    )
                )

                Divider(color = Color.Gray.copy(alpha = 0.2f))

                // VISUALIZER

                SettingSection("تنظیمات ویژوالایزر")

                SettingSwitch(
                    title = "فعال بودن ویژوالایزر",
                    checked = settings.visualizerEnabled,
                    accent = accent
                ) {
                    onSettingsChange(
                        settings.copy(visualizerEnabled = it)
                    )
                }

                SettingChoiceRow(
                    title = "نوع ویژوالایزر",
                    selected = settings.visualizer,
                    options = listOf(
                        "BARS" to "میله‌ای",
                        "WAVE" to "موجی"
                    ),
                    accent = accent
                ) { value ->
                    onSettingsChange(
                        settings.copy(visualizer = value)
                    )
                }

                Text(
                    text = "تعداد میله‌ها: ${settings.barCount}",
                    fontSize = 13.sp
                )

                Slider(
                    value = settings.barCount.toFloat(),
                    onValueChange = {
                        onSettingsChange(
                            settings.copy(barCount = it.toInt())
                        )
                    },
                    valueRange = 12f..64f,
                    steps = 51,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent
                    )
                )

                Text(
                    text = "ضخامت میله‌ها: ${settings.barThickness}",
                    fontSize = 13.sp
                )

                Slider(
                    value = settings.barThickness.toFloat(),
                    onValueChange = {
                        onSettingsChange(
                            settings.copy(barThickness = it.toInt())
                        )
                    },
                    valueRange = 2f..9f,
                    steps = 6,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent
                    )
                )

                Divider(color = Color.Gray.copy(alpha = 0.2f))

                // ICON STYLE

                SettingSection("آیکون‌های برنامه")

                SettingChoiceRow(
                    title = "حالت آیکون موسیقی",
                    selected = settings.iconMode,
                    options = listOf(
                        "NOTE" to "نت",
                        "DISC" to "دیسک",
                        "BARS" to "میله",
                        "WAVE" to "موج"
                    ),
                    accent = accent
                ) { value ->
                    onSettingsChange(
                        settings.copy(iconMode = value)
                    )
                }

                Divider(color = Color.Gray.copy(alpha = 0.2f))

                // SEEK STEP

                SettingSection("تنظیمات پخش")

                SettingChoiceRow(
                    title = "میزان پرش زمانی",
                    selected = settings.seekStep.toString(),
                    options = listOf(
                        "5" to "۵ ثانیه",
                        "10" to "۱۰ ثانیه"
                    ),
                    accent = accent
                ) { value ->
                    onSettingsChange(
                        settings.copy(seekStep = value.toInt())
                    )
                }

                Divider(color = Color.Gray.copy(alpha = 0.2f))

                SettingSection("راهنما")

                Text(
                    text = """
                        ▶ پخش و توقف: دکمه وسط
                        ⏮ آهنگ قبلی
                        ⏭ آهنگ بعدی
                        ⏪ و ⏩ پرش زمانی
                        ♥ افزودن به علاقه‌مندی‌ها
                        ⚙ تغییر تنظیمات ظاهری
                    """.trimIndent(),
                    fontSize = 13.sp,
                    lineHeight = 24.sp
                )

                SettingActionButton(
                    text = "بازگشت به تنظیمات اولیه",
                    accent = Color(0xFFE05A5A)
                ) {
                    onReset()
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "بستن",
                    color = accent
                )
            }
        }
    )
}

@Composable
private fun SettingSection(title: String) {
    Text(
        text = title,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun SettingChoiceRow(
    title: String,
    selected: String,
    options: List<Pair<String, String>>,
    accent: Color,
    onSelect: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )

        options.forEach { option ->
            val isSelected = selected == option.first

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isSelected) accent.copy(alpha = 0.13f)
                        else Color.Gray.copy(alpha = 0.07f),
                        RoundedCornerShape(10.dp)
                    )
                    .border(
                        1.dp,
                        if (isSelected) accent
                        else Color.Gray.copy(alpha = 0.2f),
                        RoundedCornerShape(10.dp)
                    )
                    .clickable {
                        onSelect(option.first)
                    }
                    .padding(11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(17.dp)
                        .background(
                            if (isSelected) accent else Color.Transparent,
                            CircleShape
                        )
                        .border(
                            1.dp,
                            if (isSelected) accent else Color.Gray,
                            CircleShape
                        )
                )

                Spacer(Modifier.width(10.dp))

                Text(
                    text = option.second,
                    fontSize = 13.sp,
                    color = if (isSelected) accent else Color.Unspecified,
                    fontWeight = if (isSelected) {
                        FontWeight.Bold
                    } else {
                        FontWeight.Normal
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    checked: Boolean,
    accent: Color,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )

        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = accent,
                checkedTrackColor = accent.copy(alpha = 0.4f)
            )
        )
    }
}

@Composable
private fun SettingActionButton(
    text: String,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                accent.copy(alpha = 0.12f),
                RoundedCornerShape(12.dp)
            )
            .border(
                1.dp,
                accent.copy(alpha = 0.6f),
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = accent,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
    }
}
