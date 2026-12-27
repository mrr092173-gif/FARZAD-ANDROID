
package com.farzad.mediaplayer

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val uri: Uri
)

private val Background = Color(0xFF090B10)
private val Panel = Color(0xFF151922)
private val PanelLight = Color(0xFF1D2330)
private val Muted = Color(0xFF929AAA)

class MainActivity : ComponentActivity() {

    private lateinit var player: ExoPlayer

    private var playerError by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        player = ExoPlayer.Builder(this).build()

        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playerError = "خطای پخش: ${error.errorCodeName}"
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    playerError = ""
                }
            }
        })

        setContent {
            FarzadPlayerScreen(
                onLoadTracks = { loadAudioTracks() },

                onPlayTrack = { tracks, index ->
                    player.stop()
                    player.clearMediaItems()

                    player.setMediaItems(
                        tracks.map { MediaItem.fromUri(it.uri) },
                        index,
                        0L
                    )

                    player.prepare()
                    player.playWhenReady = true
                },

                onToggle = {
                    if (player.isPlaying) {
                        player.pause()
                    } else {
                        if (player.playbackState == Player.STATE_IDLE) {
                            player.prepare()
                        }
                        player.play()
                    }
                },

                onNext = {
                    if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        player.play()
                    }
                },

                onPrevious = {
                    if (player.hasPreviousMediaItem()) {
                        player.seekToPreviousMediaItem()
                        player.play()
                    } else {
                        player.seekTo(0L)
                    }
                },

                onSeek = { player.seekTo(it) },

                onToggleShuffle = {
                    player.shuffleModeEnabled = !player.shuffleModeEnabled
                },

                onCycleRepeat = {
                    player.repeatMode = when (player.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                },

                currentPosition = { player.currentPosition.coerceAtLeast(0L) },
                currentDuration = { player.duration.coerceAtLeast(0L) },
                currentIndex = { player.currentMediaItemIndex },
                isPlaying = { player.isPlaying },
                isShuffle = { player.shuffleModeEnabled },
                repeatMode = { player.repeatMode },
                playbackError = { playerError }
            )
        }
    }

    private fun loadAudioTracks(): List<Track> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST
        )

        val tracks = mutableListOf<Track>()

        contentResolver.query(
            collection,
            projection,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null,
            "${MediaStore.Audio.Media.TITLE} ASC"
        )?.use { cursor ->

            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)

                tracks += Track(
                    id = id,
                    title = cursor.getString(titleCol) ?: "Unknown title",
                    artist = cursor.getString(artistCol) ?: "Unknown artist",
                    uri = ContentUris.withAppendedId(collection, id)
                )
            }
        }

        return tracks
    }

    override fun onDestroy() {
        if (::player.isInitialized) {
            player.release()
        }
        super.onDestroy()
    }
}

@Composable
private fun FarzadPlayerScreen(
    onLoadTracks: () -> List<Track>,
    onPlayTrack: (List<Track>, Int) -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    currentPosition: () -> Long,
    currentDuration: () -> Long,
    currentIndex: () -> Int,
    isPlaying: () -> Boolean,
    isShuffle: () -> Boolean,
    repeatMode: () -> Int,
    playbackError: () -> String
) {
    val context = LocalContext.current

    var tracks by remember { mutableStateOf(emptyList<Track>()) }
    var selected by remember { mutableIntStateOf(-1) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var favorites by remember { mutableStateOf(setOf<Long>()) }
    var errorMessage by remember { mutableStateOf("") }
    var shuffle by remember { mutableStateOf(false) }
    var repeat by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }

    var accent by remember { mutableStateOf(Color(0xFF20D887)) }
    var searchText by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    val permission =
        if (Build.VERSION.SDK_INT >= 33)
            Manifest.permission.READ_MEDIA_AUDIO
        else
            Manifest.permission.READ_EXTERNAL_STORAGE

    var permissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                permission
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        if (granted) tracks = onLoadTracks()
    }

    LaunchedEffect(permissionGranted) {
        if (permissionGranted) {
            tracks = onLoadTracks()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            playing = isPlaying()
            position = currentPosition()
            duration = currentDuration()
            errorMessage = playbackError()
            shuffle = isShuffle()
            repeat = repeatMode()

            val index = currentIndex()
            if (index in tracks.indices) {
                selected = index
            }

            delay(300)
        }
    }

    val activeTrack = tracks.getOrNull(selected)

    val visibleTracks = tracks.withIndex().filter { indexed ->
        val matchesSearch =
            indexed.value.title.contains(searchText, ignoreCase = true) ||
            indexed.value.artist.contains(searchText, ignoreCase = true)

        val matchesFavorite =
            !favoritesOnly || indexed.value.id in favorites

        matchesSearch && matchesFavorite
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            background = Background,
            surface = Panel
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF111923),
                            Background,
                            Color(0xFF080A0E)
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {

                Spacer(Modifier.height(24.dp))

                // HEADER
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "亗 FARZAD",
                            color = accent,
                            fontSize = 27.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp
                        )
                        Text(
                            "MEDIA PLAYER",
                            color = Color.White,
                            fontSize = 12.sp,
                            letterSpacing = 4.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            "ANDROID EDITION",
                            color = accent,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )

                        Spacer(Modifier.height(6.dp))

                        Text(
                            "⚙",
                            color = Color.White,
                            fontSize = 25.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { showSettings = true }
                                .padding(5.dp)
                        )
                    }
                }

                Spacer(Modifier.height(22.dp))

                // THEME SELECTOR
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    ThemeChip("GREEN", Color(0xFF20D887), accent) {
                        accent = Color(0xFF20D887)
                    }
                    ThemeChip("BLUE", Color(0xFF299AFF), accent) {
                        accent = Color(0xFF299AFF)
                    }
                    ThemeChip("RED", Color(0xFFFF4965), accent) {
                        accent = Color(0xFFFF4965)
                    }
                }

                Spacer(Modifier.height(22.dp))

                // NOW PLAYING
                SectionHeader("NOW PLAYING", "در حال پخش", accent)

                Spacer(Modifier.height(10.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(27.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Panel
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {

                        // COVER PLACEHOLDER
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(205.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            accent.copy(alpha = 0.35f),
                                            Color(0xFF202A39),
                                            Color(0xFF10141D)
                                        )
                                    ),
                                    RoundedCornerShape(22.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(20.dp)
                            ) {
                                drawCircle(
                                    color = accent.copy(alpha = 0.10f),
                                    radius = size.minDimension * 0.42f,
                                    style = Stroke(width = 2.dp.toPx())
                                )
                                drawCircle(
                                    color = accent.copy(alpha = 0.15f),
                                    radius = size.minDimension * 0.30f,
                                    style = Stroke(width = 2.dp.toPx())
                                )
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    "♫",
                                    color = accent,
                                    fontSize = 76.sp,
                                    fontWeight = FontWeight.Light
                                )
                                Text(
                                    "FARZAD MUSIC",
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 10.sp,
                                    letterSpacing = 3.sp
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(12.dp)
                                    .background(
                                        Color.Black.copy(alpha = 0.35f),
                                        RoundedCornerShape(20.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    "♫  PLAYER",
                                    color = accent,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(Modifier.height(18.dp))

                        Text(
                            activeTrack?.title ?: "FARZAD MEDIA PLAYER",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(Modifier.height(5.dp))

                        Text(
                            activeTrack?.artist ?: "Select a track to play",
                            color = Muted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(Modifier.height(15.dp))

                        // DECORATIVE VISUALIZER
                        MusicVisualizer(
                            accent = accent,
                            playing = playing,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(65.dp)
                        )

                        Spacer(Modifier.height(12.dp))

                        // PROGRESS
                        val progress = if (duration > 0L) {
                            (position.toFloat() / duration)
                                .coerceIn(0f, 1f)
                        } else 0f

                        Slider(
                            value = progress,
                            onValueChange = {
                                if (duration > 0L) {
                                    onSeek((it * duration).toLong())
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = Color(0xFF394150)
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                formatTime(position),
                                color = Muted,
                                fontSize = 11.sp
                            )
                            Text(
                                formatTime(duration),
                                color = Muted,
                                fontSize = 11.sp
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        // PLAYBACK CONTROLS
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ControlButton("|◀", "Previous", onPrevious)

                            Spacer(Modifier.width(20.dp))

                            Box(
                                modifier = Modifier
                                    .size(68.dp)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                accent,
                                                accent.copy(alpha = 0.72f)
                                            )
                                        ),
                                        CircleShape
                                    )
                                    .clickable { onToggle() },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (playing) "Ⅱ" else "▶",
                                    color = Color.Black,
                                    fontSize = 29.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(Modifier.width(20.dp))

                            ControlButton("▶|", "Next", onNext)
                        }

                        Spacer(Modifier.height(18.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SmallControl(
                                title = if (shuffle) "SHUFFLE ON" else "SHUFFLE",
                                symbol = "⤨",
                                active = shuffle,
                                accent = accent,
                                onClick = onToggleShuffle
                            )

                            SmallControl(
                                title = when (repeat) {
                                    Player.REPEAT_MODE_ONE -> "REPEAT ONE"
                                    Player.REPEAT_MODE_ALL -> "REPEAT ALL"
                                    else -> "REPEAT"
                                },
                                symbol = "⟳",
                                active = repeat != Player.REPEAT_MODE_OFF,
                                accent = accent,
                                onClick = onCycleRepeat
                            )
                        }

                        if (errorMessage.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                errorMessage,
                                color = Color(0xFFFF6478),
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                Spacer(Modifier.height(25.dp))

                // MUSIC LIBRARY
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "MY MUSIC",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${tracks.size} TRACKS",
                            color = accent,
                            fontSize = 10.sp,
                            letterSpacing = 2.sp
                        )
                    }

                    TextButton(
                        onClick = {
                            if (permissionGranted) {
                                tracks = onLoadTracks()
                            }
                        }
                    ) {
                        Text("↻ REFRESH", color = accent)
                    }
                }

                Spacer(Modifier.height(12.dp))

                // SEARCH
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(Panel)
                        .padding(horizontal = 15.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("⌕", color = accent, fontSize = 22.sp)
                    Spacer(Modifier.width(10.dp))

                    BasicTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = Color.White,
                            fontSize = 14.sp
                        ),
                        decorationBox = { innerTextField ->
                            Box {
                                if (searchText.isEmpty()) {
                                    Text(
                                        "جستجوی نام آهنگ یا خواننده...",
                                        color = Muted,
                                        fontSize = 13.sp
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )

                    if (searchText.isNotEmpty()) {
                        Text(
                            "×",
                            color = Muted,
                            fontSize = 21.sp,
                            modifier = Modifier.clickable {
                                searchText = ""
                            }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // LIBRARY TABS
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Panel),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LibraryTab(
                        title = "♫  ALL SONGS",
                        selected = !favoritesOnly,
                        accent = accent,
                        modifier = Modifier.weight(1f)
                    ) {
                        favoritesOnly = false
                    }

                    LibraryTab(
                        title = "♥  FAVORITES",
                        selected = favoritesOnly,
                        accent = accent,
                        modifier = Modifier.weight(1f)
                    ) {
                        favoritesOnly = true
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (!permissionGranted) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Panel)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "برای نمایش موسیقی‌ها اجازه دسترسی لازم است.",
                                color = Color.White
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    requestPermission.launch(permission)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent
                                )
                            ) {
                                Text("اجازه دسترسی", color = Color.Black)
                            }
                        }
                    }
                } else if (visibleTracks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Panel),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (tracks.isEmpty()) "No music found"
                            else if (favoritesOnly) "هنوز آهنگ محبوبی انتخاب نشده"
                            else "آهنگی با این نام پیدا نشد",
                            color = Muted,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        userScrollEnabled = false,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(visibleTracks) { _, indexed ->
                            val originalIndex = indexed.index
                            val track = indexed.value
                            val isSelected = selected == originalIndex
                            val favorite = track.id in favorites

                            TrackRow(
                                track = track,
                                selected = isSelected,
                                playing = playing && isSelected,
                                favorite = favorite,
                                accent = accent,
                                onClick = {
                                    selected = originalIndex
                                    onPlayTrack(tracks, originalIndex)
                                },
                                onFavorite = {
                                    favorites = if (favorite) {
                                        favorites - track.id
                                    } else {
                                        favorites + track.id
                                    }
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(25.dp))

                // FOOTER
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "亗 FARZAD MEDIA PLAYER 亗",
                        color = accent.copy(alpha = 0.55f),
                        fontSize = 10.sp,
                        letterSpacing = 2.sp
                    )
                }
            }
        }

        if (showSettings) {
            AlertDialog(
                onDismissRequest = { showSettings = false },
                containerColor = Panel,
                title = {
                    Text(
                        "PLAYER SETTINGS",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column {
                        Text(
                            "انتخاب رنگ برنامه",
                            color = Muted,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.height(15.dp))

                        ThemeChip(
                            "GREEN",
                            Color(0xFF20D887),
                            accent
                        ) {
                            accent = Color(0xFF20D887)
                        }

                        ThemeChip(
                            "BLUE",
                            Color(0xFF299AFF),
                            accent
                        ) {
                            accent = Color(0xFF299AFF)
                        }

                        ThemeChip(
                            "RED",
                            Color(0xFFFF4965),
                            accent
                        ) {
                            accent = Color(0xFFFF4965)
                        }

                        Spacer(Modifier.height(12.dp))
                        Text(
                            "تنظیمات پیشرفته در مراحل بعد اضافه می‌شوند.",
                            color = Muted,
                            fontSize = 11.sp
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSettings = false }) {
                        Text("بستن", color = accent)
                    }
                }
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(28.dp)
                .background(accent, RoundedCornerShape(5.dp))
        )

        Spacer(Modifier.width(10.dp))

        Column {
            Text(
                title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
            Text(
                subtitle,
                color = Muted,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun ThemeChip(
    title: String,
    color: Color,
    selectedColor: Color,
    onClick: () -> Unit
) {
    val selected = color == selectedColor

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) color.copy(alpha = 0.18f)
                else PanelLight
            )
            .clickable { onClick() }
            .padding(horizontal = 15.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            title,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 1.sp
        )
    }
}

@Composable
private fun ControlButton(
    symbol: String,
    description: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            symbol,
            color = Color.White,
            fontSize = 25.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SmallControl(
    title: String,
    symbol: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            symbol,
            color = if (active) accent else Muted,
            fontSize = 22.sp
        )
        Text(
            title,
            color = if (active) accent else Muted,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun LibraryTab(
    title: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) accent.copy(alpha = 0.15f)
                else Color.Transparent
            )
            .clickable { onClick() }
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            title,
            color = if (selected) accent else Muted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun TrackRow(
    track: Track,
    selected: Boolean,
    playing: Boolean,
    favorite: Boolean,
    accent: Color,
    onClick: () -> Unit,
    onFavorite: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) accent.copy(alpha = 0.13f)
                else Panel
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(45.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(
                    if (selected) accent.copy(alpha = 0.2f)
                    else PanelLight
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (playing) "♫" else "♪",
                color = accent,
                fontSize = 24.sp
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                color = if (selected) accent else Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(4.dp))

            Text(
                track.artist,
                color = Muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Text(
            if (favorite) "♥" else "♡",
            color = if (favorite) accent else Muted,
            fontSize = 23.sp,
            modifier = Modifier
                .clickable { onFavorite() }
                .padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun MusicVisualizer(
    accent: Color,
    playing: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "visualizer")

    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 1500,
                easing = LinearEasing
            )
        ),
        label = "visualizer-phase"
    )

    Canvas(modifier = modifier) {
        val count = 42
        val gap = 4.dp.toPx()
        val barWidth = (size.width - gap * (count - 1)) / count
        val centerY = size.height / 2f

        for (i in 0 until count) {
            val wave = abs(
                sin(
                    phase + i * 0.38f
                )
            )

            val heightFactor = if (playing) {
                0.15f + wave * 0.85f
            } else {
                0.12f + (i % 5) * 0.035f
            }

            val barHeight = size.height * heightFactor

            drawRoundRect(
                color = accent.copy(
                    alpha = if (playing) 0.65f + wave * 0.35f else 0.35f
                ),
                topLeft = androidx.compose.ui.geometry.Offset(
                    x = i * (barWidth + gap),
                    y = centerY - barHeight / 2f
                ),
                size = androidx.compose.ui.geometry.Size(
                    width = barWidth,
                    height = barHeight
                ),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                    x = barWidth,
                    y = barWidth
                )
            )
        }
    }
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = milliseconds / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
