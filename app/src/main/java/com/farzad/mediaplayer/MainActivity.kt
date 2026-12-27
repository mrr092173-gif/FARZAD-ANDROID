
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val uri: Uri
)

class MainActivity : ComponentActivity() {

    private lateinit var player: ExoPlayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        player = ExoPlayer.Builder(this).build()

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
                currentPosition = { player.currentPosition.coerceAtLeast(0L) },
                currentDuration = { player.duration.coerceAtLeast(0L) },
                currentIndex = { player.currentMediaItemIndex },
                isPlaying = { player.isPlaying },
                playbackError = { playerError }
            )
        }
    }

    private var playerError by mutableStateOf("")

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
    currentPosition: () -> Long,
    currentDuration: () -> Long,
    currentIndex: () -> Int,
    isPlaying: () -> Boolean,
    playbackError: () -> String
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    var tracks by remember { mutableStateOf(emptyList<Track>()) }
    var selected by remember { mutableIntStateOf(-1) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var favorites by remember { mutableStateOf(setOf<Long>()) }
    var errorMessage by remember { mutableStateOf("") }

    var accent by remember { mutableStateOf(Color(0xFF20D887)) }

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

            val index = currentIndex()
            if (index in tracks.indices) {
                selected = index
            }

            delay(300)
        }
    }

    val activeTrack = tracks.getOrNull(selected)

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            background = Color(0xFF090D0B),
            surface = Color(0xFF151D19)
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF090D0B)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
            ) {

                Spacer(Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "亗 FARZAD",
                            color = accent,
                            fontSize = 25.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            "MEDIA PLAYER",
                            color = Color.LightGray,
                            fontSize = 12.sp,
                            letterSpacing = 3.sp
                        )
                    }

                    Text(
                        "ANDROID",
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .background(
                                accent.copy(alpha = 0.12f),
                                RoundedCornerShape(20.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }

                Spacer(Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ThemeButton("GREEN", Color(0xFF20D887), accent) {
                        accent = Color(0xFF20D887)
                    }
                    ThemeButton("BLUE", Color(0xFF299AFF), accent) {
                        accent = Color(0xFF299AFF)
                    }
                    ThemeButton("RED", Color(0xFFFF4965), accent) {
                        accent = Color(0xFFFF4965)
                    }
                }

                Spacer(Modifier.height(20.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFF151D19)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {

                        Text(
                            "NOW PLAYING",
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 3.sp
                        )

                        Spacer(Modifier.height(16.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            accent.copy(alpha = 0.8f),
                                            Color(0xFF101A14),
                                            Color(0xFF202C25)
                                        )
                                    ),
                                    RoundedCornerShape(22.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "♫",
                                color = Color.White,
                                fontSize = 90.sp,
                                fontWeight = FontWeight.Light
                            )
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
                            color = Color.LightGray,
                            fontSize = 13.sp
                        )

                        if (errorMessage.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                errorMessage,
                                color = Color(0xFFFF6478),
                                fontSize = 12.sp
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        val progress = if (duration > 0L) {
                            (position.toFloat() / duration).coerceIn(0f, 1f)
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
                                inactiveTrackColor = Color.DarkGray
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                formatTime(position),
                                color = Color.LightGray,
                                fontSize = 11.sp
                            )
                            Text(
                                formatTime(duration),
                                color = Color.LightGray,
                                fontSize = 11.sp
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onPrevious,
                                modifier = Modifier.size(52.dp)
                            ) {
                                Icon(
                                    Icons.Default.SkipPrevious,
                                    contentDescription = "Previous",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }

                            Spacer(Modifier.width(20.dp))

                            IconButton(
                                onClick = onToggle,
                                modifier = Modifier
                                    .size(68.dp)
                                    .background(accent, CircleShape)
                            ) {
                                Icon(
                                    if (playing) Icons.Default.Pause
                                    else Icons.Default.PlayArrow,
                                    contentDescription = "Play Pause",
                                    tint = Color.Black,
                                    modifier = Modifier.size(40.dp)
                                )
                            }

                            Spacer(Modifier.width(20.dp))

                            IconButton(
                                onClick = onNext,
                                modifier = Modifier.size(52.dp)
                            ) {
                                Icon(
                                    Icons.Default.SkipNext,
                                    contentDescription = "Next",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "MY MUSIC",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${tracks.size} TRACKS",
                            color = accent,
                            fontSize = 11.sp
                        )
                    }

                    TextButton(
                        onClick = {
                            if (permissionGranted) {
                                tracks = onLoadTracks()
                            }
                        }
                    ) {
                        Text("REFRESH", color = accent)
                    }
                }

                Spacer(Modifier.height(8.dp))

                if (!permissionGranted) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "برای نمایش آهنگ‌ها اجازه دسترسی لازم است.",
                            color = Color.White
                        )

                        Spacer(Modifier.height(12.dp))

                        Button(
                            onClick = {
                                requestPermission.launch(permission)
                            }
                        ) {
                            Text("اجازه دسترسی")
                        }
                    }
                } else if (tracks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No music found",
                            color = Color.LightGray
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 350.dp),
                        userScrollEnabled = false,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(tracks) { index, track ->

                            val isSelected = selected == index
                            val favorite = track.id in favorites

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isSelected) {
                                            accent.copy(alpha = 0.12f)
                                        } else {
                                            Color(0xFF151D19)
                                        },
                                        RoundedCornerShape(15.dp)
                                    )
                                    .clickable {
                                        selected = index
                                        onPlayTrack(tracks, index)
                                    }
                                    .padding(12.dp),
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
                                        if (isSelected && playing) "♫" else "♪",
                                        color = accent,
                                        fontSize = 23.sp
                                    )
                                }

                                Spacer(Modifier.width(12.dp))

                                Column(Modifier.weight(1f)) {
                                    Text(
                                        track.title,
                                        color = if (isSelected) accent else Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        track.artist,
                                        color = Color.Gray,
                                        fontSize = 12.sp,
                                        maxLines = 1
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        favorites = if (favorite) {
                                            favorites - track.id
                                        } else {
                                            favorites + track.id
                                        }
                                    }
                                ) {
                                    Text(
                                        if (favorite) "♥" else "♡",
                                        color = if (favorite) accent else Color.Gray,
                                        fontSize = 23.sp
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    "亗 FARZAD MEDIA PLAYER 亗",
                    color = accent.copy(alpha = 0.6f),
                    fontSize = 10.sp,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun ThemeButton(
    title: String,
    color: Color,
    selectedColor: Color,
    onClick: () -> Unit
) {
    val selected = color == selectedColor

    TextButton(
        onClick = onClick,
        modifier = Modifier.background(
            if (selected) color.copy(alpha = 0.18f)
            else Color(0xFF151D19),
            RoundedCornerShape(12.dp)
        )
    ) {
        Text(
            title,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
    }
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = milliseconds / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
