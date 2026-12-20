package com.example.sporttv

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.PlayerView
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

private val SportTvColors = darkColorScheme(
    primary = Color(0xFF22C55E),
    onPrimary = Color(0xFF052E16),
    background = Color(0xFF0B0F14),
    surface = Color(0xFF131922),
    surfaceVariant = Color(0xFF1B2330),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = Color(0xFFEF4444),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationHelper.ensureChannel(this)

        setContent {
            MaterialTheme(colorScheme = SportTvColors) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SportTvScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SportTvScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { ChannelRepository() }

    var isLoadingChannels by remember { mutableStateOf(true) }
    var channelsError by remember { mutableStateOf<String?>(null) }
    var channels by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var usedFallback by remember { mutableStateOf(false) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Tous") }
    var selectedChannel by remember { mutableStateOf<Channel?>(null) }

    var isLoadingMatches by remember { mutableStateOf(true) }
    var matchesError by remember { mutableStateOf<String?>(null) }
    var matches by remember { mutableStateOf<List<SportMatch>>(emptyList()) }
    var pendingMatchForPermission by remember { mutableStateOf<SportMatch?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pending = pendingMatchForPermission
        pendingMatchForPermission = null
        if (granted && pending != null) {
            scheduleMatchReminder(context, pending)
        } else if (!granted) {
            Toast.makeText(
                context,
                "Permission de notification refusée.",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun loadPlaylist() {
        scope.launch {
            isLoadingChannels = true
            channelsError = null
            repository.loadChannels()
                .onSuccess { result ->
                    channels = result.channels
                    usedFallback = result.usedFallback
                    if (selectedChannel == null) {
                        selectedChannel = result.channels.firstOrNull()
                    }
                }
                .onFailure { err ->
                    channelsError = err.message ?: "Erreur lors du chargement de la playlist M3U."
                }
            isLoadingChannels = false
        }
    }

    fun loadMatches(category: String) {
        scope.launch {
            isLoadingMatches = true
            matchesError = null
            val mappedSport = SportsApi.mapCategoryToSport(category)
            SportsApi.todayMatches(sport = mappedSport)
                .onSuccess { list -> matches = list.take(3) }
                .onFailure { err ->
                    matchesError = err.message ?: "Impossible de charger les matchs du jour."
                }
            isLoadingMatches = false
        }
    }

    LaunchedEffect(Unit) {
        loadPlaylist()
        loadMatches(selectedCategory)
    }

    LaunchedEffect(selectedCategory) {
        loadMatches(selectedCategory)
    }

    val categories = remember(channels) {
        val dynamic = channels.map { it.groupTitle }.distinct().sorted().take(12)
        listOf("Tous") + dynamic
    }

    val filteredChannels = remember(channels, searchQuery, selectedCategory) {
        channels.filter { channel ->
            val matchCategory = selectedCategory == "Tous" ||
                channel.groupTitle.equals(selectedCategory, ignoreCase = true)
            val query = searchQuery.trim()
            val matchSearch = query.isEmpty() ||
                channel.name.contains(query, ignoreCase = true) ||
                channel.groupTitle.contains(query, ignoreCase = true)
            matchCategory && matchSearch
        }
    }

    fun onReminderClick(match: SportMatch) {
        if (match.kickoffEpochMs == null) {
            Toast.makeText(context, "Heure de début inconnue", Toast.LENGTH_SHORT).show()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationHelper.hasNotificationPermission(context)
        ) {
            pendingMatchForPermission = match
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        scheduleMatchReminder(context, match)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "SportTV",
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0B0F14),
                    titleContentColor = Color(0xFFF1F5F9),
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Lecteur HLS ExoPlayer (Media3 1.11.1)
            item {
                val active = selectedChannel
                if (active != null) {
                    HlsVideoPlayer(
                        channel = active,
                        onRetry = { loadPlaylist() },
                    )
                }
            }

            // 2. Section Matchs du jour (max 3, tier gratuit)
            item {
                Text(
                    text = "Matchs du jour (max 3, tier gratuit)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            item {
                when {
                    isLoadingMatches -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Chargement des matchs…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    matchesError != null -> {
                        ErrorBanner(
                            message = matchesError.orEmpty(),
                            onRetry = { loadMatches(selectedCategory) },
                        )
                    }

                    matches.isEmpty() -> {
                        Text(
                            text = "Aucun match retourné aujourd'hui pour cette discipline.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            matches.forEach { match ->
                                MatchCard(
                                    match = match,
                                    onSetReminder = { onReminderClick(match) },
                                )
                            }
                        }
                    }
                }
            }

            // 3. Recherche et filtres catégories
            item {
                HorizontalDivider(color = Color(0x14FFFFFF))
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (usedFallback) "Chaînes (source de secours index.m3u)" else "Chaînes en direct",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Rechercher une chaîne…") },
                    shape = RoundedCornerShape(12.dp),
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories) { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = { Text(category, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }
            }

            // 4. Liste des chaînes M3U avec états chargement/erreur
            when {
                isLoadingChannels -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }

                channelsError != null -> {
                    item {
                        ErrorBanner(
                            message = channelsError.orEmpty(),
                            onRetry = { loadPlaylist() },
                        )
                    }
                }

                filteredChannels.isEmpty() -> {
                    item {
                        Text(
                            text = "Aucune chaîne ne correspond à votre recherche.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                }

                else -> {
                    items(filteredChannels, key = { it.url }) { channel ->
                        ChannelRow(
                            channel = channel,
                            isSelected = selectedChannel?.url == channel.url,
                            onClick = { selectedChannel = channel },
                        )
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun HlsVideoPlayer(
    channel: Channel,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    var playbackError by remember(channel.url) { mutableStateOf<String?>(null) }
    var isBuffering by remember(channel.url) { mutableStateOf(true) }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playbackError = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playbackError = "Flux indisponible ou géo-restreint (${error.errorCodeName})."
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(channel.url) {
        playbackError = null
        isBuffering = true
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("SportTV-Android/1.0")
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
        val mediaItem = MediaItem.fromUri(channel.url)
        val hlsSource = HlsMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
        exoPlayer.setMediaSource(hlsSource)
        exoPlayer.prepare()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            if (isBuffering && playbackError == null) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }

            if (playbackError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xDD0B0F14))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = playbackError.orEmpty(),
                        color = Color(0xFFFCA5A5),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            playbackError = null
                            isBuffering = true
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                            onRetry()
                        },
                    ) {
                        Text("Réessayer")
                    }
                }
            }
        }

        Column {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = channel.groupTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MatchCard(
    match: SportMatch,
    onSetReminder: () -> Unit,
) {
    val kickoffLabel = remember(match.kickoffEpochMs) {
        match.kickoffEpochMs?.let { epoch ->
            DateTimeFormatter.ofPattern("HH:mm")
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(epoch))
        } ?: "Heure inconnue"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = match.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${match.league} · $kickoffLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Button(
                onClick = onSetReminder,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Text("Rappel -15m", maxLines = 1)
            }
        }
    }
}

@Composable
private fun ChannelRow(
    channel: Channel,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (isSelected) Color(0xFF1A2E22) else MaterialTheme.colorScheme.surface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model = channel.logoUrl,
            contentDescription = channel.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0F172A)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = channel.groupTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (isSelected) {
            Text(
                text = "Lecture",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onRetry: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2B1416)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                color = Color(0xFFFCA5A5),
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = onRetry) {
                Text("Réessayer", color = Color(0xFFF1F5F9))
            }
        }
    }
}

private fun scheduleMatchReminder(context: Context, match: SportMatch) {
    val kickoffMs = match.kickoffEpochMs
    if (kickoffMs == null) {
        Toast.makeText(context, "Heure de début inconnue", Toast.LENGTH_SHORT).show()
        return
    }

    val remindAtMs = kickoffMs - TimeUnit.MINUTES.toMillis(15)
    val delayMs = remindAtMs - System.currentTimeMillis()
    if (delayMs <= 0L) {
        Toast.makeText(
            context,
            "Le match commence dans moins de 15 minutes ou est déjà lancé.",
            Toast.LENGTH_SHORT,
        ).show()
        return
    }

    val inputData = Data.Builder()
        .putString(MatchReminderWorker.KEY_MATCH_ID, match.id)
        .putString(MatchReminderWorker.KEY_MATCH_TITLE, match.title)
        .putString(MatchReminderWorker.KEY_MATCH_LEAGUE, match.league)
        .build()

    val request = OneTimeWorkRequestBuilder<MatchReminderWorker>()
        .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
        .setInputData(inputData)
        .build()

    WorkManager.getInstance(context).enqueueUniqueWork(
        "reminder_${match.id}",
        ExistingWorkPolicy.REPLACE,
        request,
    )

    Toast.makeText(
        context,
        "Rappel programmé 15 min avant ${match.title}",
        Toast.LENGTH_SHORT,
    ).show()
}
