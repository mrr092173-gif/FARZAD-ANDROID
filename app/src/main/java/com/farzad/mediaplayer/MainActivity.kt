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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer

data class Track(val id: Long, val title: String, val artist: String, val uri: Uri)

class MainActivity : ComponentActivity() {
    private lateinit var player: ExoPlayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = ExoPlayer.Builder(this).build()
        setContent {
            FarzadPlayerScreen(
                onLoadTracks = { loadAudioTracks() },
                onPlayTrack = { tracks, index ->
                    player.setMediaItems(tracks.map { MediaItem.fromUri(it.uri) }, index, 0L)
                    player.prepare()
                    player.play()
                },
                onToggle = {
                    if (player.isPlaying) player.pause() else player.play()
                },
                onNext = { if (player.hasNextMediaItem()) player.seekToNextMediaItem() },
                onPrevious = { if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem() },
                isPlaying = { player.isPlaying }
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
            collection, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null, "${MediaStore.Audio.Media.TITLE} ASC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                tracks += Track(
                    id,
                    cursor.getString(titleCol) ?: "Unknown title",
                    cursor.getString(artistCol) ?: "Unknown artist",
                    ContentUris.withAppendedId(collection, id)
                )
            }
        }
        return tracks
    }

    override fun onDestroy() {
        player.release()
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
    isPlaying: () -> Boolean
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var tracks by remember { mutableStateOf(emptyList<Track>()) }
    var selected by remember { mutableIntStateOf(-1) }
    var playing by remember { mutableStateOf(false) }
    var permissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
                else Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permission = if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        if (granted) tracks = onLoadTracks()
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF20C878),
        background = Color(0xFF101410),
        surface = Color(0xFF1A211C)
    )) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF101410)) {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Text("亗 FARZAD MEDIA PLAYER 亗", color = Color(0xFF20C878),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("ANDROID EDITION", color = Color.LightGray,
                    style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(24.dp))

                if (!permissionGranted) {
                    Text("برای نمایش آهنگ‌های گوشی، اجازه دسترسی به فایل‌های صوتی لازم است.",
                        color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { requestPermission.launch(permission) }) {
                        Text("اجازه دسترسی")
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("آهنگ‌های من", color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f))
                        TextButton(onClick = { tracks = onLoadTracks() }) { Text("بازخوانی") }
                    }
                    if (tracks.isEmpty()) {
                        Text("هنوز آهنگی پیدا نشد.", color = Color.LightGray)
                    } else {
                        LazyColumn(Modifier.weight(1f)) {
                            items(tracks) { track ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable {
                                            selected = tracks.indexOf(track)
                                            onPlayTrack(tracks, selected)
                                            playing = true
                                        }
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(track.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        Text(track.artist, color = Color.LightGray,
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (tracks.getOrNull(selected)?.id == track.id) {
                                        Text("در حال انتخاب", color = Color(0xFF20C878))
                                    }
                                }
                                HorizontalDivider(color = Color(0xFF303A33))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth()
                        .background(Color(0xFF1A211C), RoundedCornerShape(18.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onPrevious(); playing = isPlaying() }) {
                        Icon(Icons.Default.SkipPrevious, "Previous", tint = Color.White)
                    }
                    IconButton(onClick = { onToggle(); playing = !playing }) {
                        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            "Play or pause", tint = Color(0xFF20C878))
                    }
                    IconButton(onClick = { onNext(); playing = isPlaying() }) {
                        Icon(Icons.Default.SkipNext, "Next", tint = Color.White)
                    }
                }
            }
        }
    }
}
