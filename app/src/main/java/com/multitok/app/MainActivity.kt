package com.multitok.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MultiTokApp() }
    }
}

@Composable
private fun MultiTokApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val players = remember { List(5) { ExoPlayer.Builder(context).build() } }
    var videos by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var currentIndex by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var audioWindow by remember { mutableIntStateOf(0) }
    var syncEnabled by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("أضف فيديوهات من جهازك للبدء") }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { selected ->
        if (selected.isNotEmpty()) {
            val accepted = selected.filter { uri ->
                context.contentResolver.getType(uri)?.startsWith("video/") == true
            }
            if (accepted.isEmpty()) {
                status = "لم يتم اختيار ملفات فيديو صالحة"
            } else {
                accepted.forEach { uri ->
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                }
                videos = accepted
                currentIndex = 0
                loadCurrentVideo(players, accepted[0], audioWindow)
                status = "تم تحميل ${accepted.size} فيديوهات"
            }
        }
    }

    fun selectVideo(index: Int) {
        if (videos.isEmpty()) return
        currentIndex = index.coerceIn(0, videos.lastIndex)
        loadCurrentVideo(players, videos[currentIndex], audioWindow)
        if (isPlaying) players.forEach { it.play() }
    }

    fun playAll() {
        if (videos.isEmpty()) {
            status = "أضف فيديو واحداً على الأقل أولاً"
            return
        }
        players.forEachIndexed { index, player ->
            player.volume = if (index == audioWindow) 1f else 0f
            player.playWhenReady = true
        }
        isPlaying = true
        status = "التشغيل الجماعي نشط"
    }

    fun pauseAll() {
        players.forEach { it.pause() }
        isPlaying = false
        status = "تم إيقاف جميع النوافذ"
    }

    // Best-effort drift correction: each player remains an independent decoder.
    LaunchedEffect(syncEnabled, isPlaying, videos, currentIndex) {
        while (isActive && syncEnabled && isPlaying && videos.isNotEmpty()) {
            delay(500)
            val reference = players.firstOrNull()?.currentPosition ?: 0L
            players.drop(1).forEach { player ->
                val drift = kotlin.math.abs(player.currentPosition - reference)
                if (drift > 120L) {
                    player.seekTo(reference)
                }
            }
        }
    }

    LaunchedEffect(audioWindow) {
        players.forEachIndexed { index, player ->
            player.volume = if (index == audioWindow) 1f else 0f
        }
    }

    DisposableEffect(lifecycleOwner, players) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> players.forEach { it.pause() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            players.forEach { runCatching { it.release() } }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFB49AFF),
            background = Color(0xFF0B0B10),
            surface = Color(0xFF171720)
        )
    ) {
        Scaffold(
            containerColor = Color(0xFF0B0B10),
            topBar = {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("MULTITOK", color = Color.White, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black)
                    Text("نموذج مزامنة خمس نوافذ فيديو", color = Color.LightGray,
                        style = MaterialTheme.typography.bodySmall)
                }
            },
            bottomBar = {
                Column(
                    Modifier.fillMaxWidth().background(Color(0xFF14141C))
                        .navigationBarsPadding().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(status, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { picker.launch(arrayOf("video/*")) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("إضافة فيديوهات")
                        }
                        FilledTonalButton(
                            onClick = { if (isPlaying) pauseAll() else playAll() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(if (isPlaying) "إيقاف" else "تشغيل")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selectVideo(currentIndex - 1) }, enabled = videos.isNotEmpty()) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = "الفيديو السابق", tint = Color.White)
                        }
                        Text(
                            if (videos.isEmpty()) "لا توجد فيديوهات" else "${currentIndex + 1} / ${videos.size}",
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { selectVideo(currentIndex + 1) }, enabled = videos.isNotEmpty()) {
                            Icon(Icons.Default.SkipNext, contentDescription = "الفيديو التالي", tint = Color.White)
                        }
                        Text("الصوت:", color = Color.LightGray)
                        var expanded by remember { mutableStateOf(false) }
                        Box {
                            TextButton(onClick = { expanded = true }) { Text("${audioWindow + 1}") }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                (0..4).forEach { index ->
                                    DropdownMenuItem(
                                        text = { Text("النافذة ${index + 1}") },
                                        onClick = { audioWindow = index; expanded = false }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("كتم الجميع") },
                                    onClick = {
                                        players.forEach { it.volume = 0f }
                                        audioWindow = -1
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = syncEnabled, onCheckedChange = { syncEnabled = it })
                        Spacer(Modifier.width(8.dp))
                        Text("تصحيح التزامن تلقائياً", color = Color.LightGray)
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 8.dp)) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(players) { index, player ->
                        VideoTile(index = index, player = player, modifier = Modifier.fillMaxWidth())
                    }
                }
                Text(
                    "ملاحظة: هذا نموذج بخمس مشغلات مستقلة لملفات الفيديو المحلية، وليس خمس جلسات TikTok.",
                    color = Color(0xFFFFD28A),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }
        }
    }
}

private fun loadCurrentVideo(players: List<ExoPlayer>, uri: Uri, audioWindow: Int) {
    players.forEachIndexed { index, player ->
        player.setMediaItem(MediaItem.fromUri(uri))
        player.volume = if (index == audioWindow) 1f else 0f
        player.prepare()
        player.seekTo(0L)
    }
}

@Composable
private fun VideoTile(index: Int, player: ExoPlayer, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(Color(0xFF171720), RoundedCornerShape(12.dp))
            .padding(4.dp)
    ) {
        Text("النافذة ${index + 1}", color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp))
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    this.player = player
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                }
            },
            update = { it.player = player },
            modifier = Modifier.fillMaxWidth().aspectRatio(0.72f)
        )
    }
}