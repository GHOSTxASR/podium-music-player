package app.podium

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.podium.core.common.Clock
import app.podium.core.common.DiskActivity
import app.podium.core.database.DatabaseEquivalenceStore
import app.podium.core.database.DatabaseFavorites
import app.podium.core.database.DatabaseQueueStore
import app.podium.core.database.LibraryStore
import app.podium.core.database.LocalPlaylistStore
import app.podium.core.database.OnlineLibraryStore
import app.podium.core.database.PodiumDatabase
import app.podium.core.designsystem.shell.BatteryLevel
import app.podium.core.model.SourceId
import app.podium.player.api.AutoplaySettings
import app.podium.player.api.PlayIntent
import app.podium.player.api.SourceRecommendationEngine
import app.podium.player.api.SleepTimer
import app.podium.player.api.TrackCatalog
import app.podium.player.service.BuildConfigFlags
import app.podium.player.service.MediaControllerPlaybackController
import app.podium.player.service.PlaybackDependencies
import app.podium.player.service.SystemVolumeController
import app.podium.sources.api.ArtworkResolver
import app.podium.sources.api.SourceHealthMonitor
import app.podium.sources.api.MusicEnvironment
import app.podium.sources.api.SourceRegistry
import app.podium.sources.api.SourceSettings
import app.podium.sources.api.matching.TrackMatcher
import app.podium.sources.api.resolve.StreamResolver
import app.podium.sources.local.LocalMusicSource
import app.podium.sources.youtubemusic.YouTubeMusicSource
import app.podium.player.api.OwnerAwarePlaybackController
import app.podium.player.remote.MediaSessionRemotePlayback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The composition root (ADR-009): every long-lived object is built here, once. Nothing below this
 * file knows which concrete sources exist.
 */
class AppGraph(val context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val clock: Clock = Clock.System

    val health = SourceHealthMonitor(clock)
    val registry = SourceRegistry(health)
    val matcher = TrackMatcher()
    /** The library database (ADR-004, D-31): library cache, favorites, the saved queue. */
    val database = PodiumDatabase.create(context)

    /**
     * Which copies on different sources are the same recording (D-35, D-36): EXACT matches learnt from
     * searches and the listener's "not the same song", kept across restarts; used to play a twin.
     */
    val equivalence = DatabaseEquivalenceStore(database, appScope).also { store -> appScope.launch { store.load() } }

    /** Secrets for sources the listener signs in to (D-37): sealed with a Keystore key, never logged. */
    val credentials = KeystoreCredentialStore(context)

    /**
     * Custom sources (D-91): addons the listener added for their streams. Asked first, in their order,
     * for an EXACT copy of an online song; the song's own source is the fallback. Never in the registry.
     */
    val customSources = CustomSources(credentials, health, appScope, clock::nowMillis)
    val resolver = StreamResolver(registry, health, matcher, clock, equivalence = equivalence, preferred = customSources)

    val libraryStore = LibraryStore(database)
    val catalog = TrackCatalog(registry) { id -> libraryStore.track(id) }

    /** A song with its album's and artists' pages, looked up on its source when a list left them out (D-79, D-80). */
    val songPages = SongPages(catalog, registry, appScope)
    val queueStore = DatabaseQueueStore(database)
    val artwork = ArtworkResolver(registry)

    val localSource = LocalMusicSource(context, appScope)

    /** Which sources are on (D-35): stored, applied once every source is registered. */
    val sourceSettings = SourceSettings(registry, SharedPrefsSourcePreferences(context))

    /** Where Podium hands YouTube Music songs to play (YOUTUBE_MUSIC_ARCHITECTURE §8): the official app. */
    val remotePlayback = MediaSessionRemotePlayback(
        context,
        appScope,
        YouTubeMusicSource.PROVIDER_APP_PACKAGE,
        returnToPodium = {
            if (deviceSettings.stayInPodium.value) Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT) else null
        },
    )

    /**
     * ONLINE (D-38, D-48): YouTube Music — its catalogue and the listener's account read here, its
     * songs played by Podium itself. The device's own browser user agent, warmed off the main thread.
     */
    /**
     * Podium's own updates (D-99): GitHub's newest release, offered in a notice; installed through
     * Android's installer once it's checked to be this app, newer, and signed by the same key. Release
     * builds check by themselves; debug builds (another package) only open the release's page.
     */
    internal val updates = app.podium.update.UpdateCenter(
        net = app.podium.update.HttpsUpdateNet("Podium/${BuildConfig.VERSION_NAME} (update check)"),
        store = app.podium.update.PrefsUpdateStore(context),
        installer = app.podium.update.PackageUpdateInstaller(context),
        current = app.podium.update.Version.of(BuildConfig.VERSION_NAME) ?: app.podium.update.Version(listOf(0), "0"),
        downloads = java.io.File(context.cacheDir, "updates"),
        scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO),
        checksByItself = !BuildConfig.DEBUG,
        canInstallReleases = !BuildConfig.DEBUG,
    )

    /** Runs the online source's player script for its backup apps (D-98), off the app's own process. */
    internal val scriptEngine = AndroidScriptEngine(context)

    val youtubeMusic = YouTubeMusicSource(
        credentials,
        userAgent = { webUserAgent },
        region = { java.util.Locale.getDefault().country.takeIf { it.length == 2 } ?: "US" },
        streamMemory = PrefsStreamWalkMemory(context),
        // The backup apps' player script (D-98): run off the app's process, kept prepared in the cache.
        scriptEngine = scriptEngine,
        scriptCache = app.podium.sources.youtubemusic.DirectoryPlayerScriptCache(java.io.File(context.cacheDir, "player-scripts")),
        // A hidden page the online source mints its PoTokens in (D-98).
        pages = HiddenOriginPages(context),
    )

    @Volatile
    private var webUserAgent: String =
        "Mozilla/5.0 (Linux; Android ${android.os.Build.VERSION.RELEASE}) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36"

    init {
        BuildConfigFlags.checkMirror = BuildConfig.DEBUG
        installDebugDiagnostics(this)
        registry.register(localSource)
        registry.register(youtubeMusic)
        // Every online song plays from it or falls back to it: never benched for failures (D-111, issue #22).
        health.usePolicy(youtubeMusic.descriptor.id, app.podium.sources.api.HealthPolicy.FALLBACK)
        buildVariantSources(context).forEach { registry.register(it) }
        sourceSettings.apply()
        RetiredSources.cleanUp(context, credentials)
        appScope.launch(Dispatchers.IO) {
            runCatching { android.webkit.WebSettings.getDefaultUserAgent(context) }.getOrNull()?.let {
                webUserAgent = it
            }
        }
    }

    val environments = Environments(registry)

    /** Whether a song's source can only play it in another app (provider-neutral: by route). */
    fun playsRemotely(track: app.podium.core.model.Track): Boolean {
        val routes = registry.get(track.source.sourceId)?.playback?.routes ?: return false
        return app.podium.core.model.PlaybackRoute.REMOTE in routes && app.podium.core.model.PlaybackRoute.DIRECT !in routes
    }

    /** Debug-only narrowing of the library to one source (see DebugCommands); null = everything. */
    val libraryScope = MutableStateFlow<SourceId?>(null)
    val library = DatabaseLibraryRepository(registry, libraryStore, catalog, appScope, libraryScope)
    val artworkLoader = ResolvingArtworkLoader(artwork)
    val deviceSettings = SharedPrefsDeviceSettings(context)
    /** Local favorites only (Music ▸ Favorites). */
    val localFavorites = DatabaseFavorites(database, appScope).also { LegacyFavorites.moveInto(context, it, appScope) }

    /** The listener's playlists of the music on this phone (Music ▸ Playlists, D-106). */
    val playlists = DatabasePlaylists(LocalPlaylistStore(database), appScope)

    /** ONLINE's own library: liked songs, playlists, history (D-34), per account (D-38). */
    val onlineStore = OnlineLibraryStore(database)
    val online = OnlineMusicRepository(registry, health, onlineStore, catalog, appScope)

    /**
     * Playlists in from files and Spotify links, and out as M3U or CSV (D-114): each song found in the
     * world its playlist is in (D-34), the phone's music or the online catalogue.
     */
    /** ONLINE's playlists kept in step with the signed-in account's (D-115). */
    val playlistSync = app.podium.transfer.OnlinePlaylistSync(context, appScope, registry, onlineStore).also { it.start() }

    val transfer = app.podium.transfer.PlaylistTransfer(
        context = context,
        scope = appScope,
        library = library,
        local = playlists,
        online = online,
        catalogue = {
            registry.ordered(app.podium.sources.api.MusicEnvironment.ONLINE).firstNotNullOfOrNull { s -> s.catalog?.let { s.descriptor.id to it } }
        },
        userAgent = PODIUM_USER_AGENT,
    )

    /** Settings ▸ YouTube Music: the account, the app that plays, and how hand-off behaves. */
    val onlineService = AppOnlineServiceSettings(this)

    /** The heart on Now Playing: routed to local favorites or ONLINE's liked songs by the song's environment. */
    val favorites = EnvironmentFavorites(localFavorites, online, environments, { catalog.cached(it) ?: libraryStore.track(it) }, appScope)

    val recommendations = SourceRecommendationEngine(registry, equivalence::exactEquivalents)

    val autoplaySettings: StateFlow<AutoplaySettings> = combine(
        deviceSettings.autoplay, deviceSettings.onlineRecommendations, deviceSettings.avoidRepeats,
    ) { on, recs, repeats -> AutoplaySettings(on, recs, repeats) }
        .stateIn(appScope, SharingStarted.Eagerly, AutoplaySettings())

    /**
     * The sleep timer (D-75): shared by the screens that set it and the player that carries it
     * out. Podium's own player fades and pauses itself; music another app plays is paused too.
     */
    val sleepTimer = SleepTimer(appScope, android.os.SystemClock::elapsedRealtime).also { timer ->
        appScope.launch { timer.expired.collect { if (playbackController.snapshot.value.owner != app.podium.player.api.PlaybackOwner.Podium) playbackController.pause() } }
    }

    private var listening = false

    /** Start recording online listening history (once the player is connected). */
    fun startListening() {
        if (listening) return
        listening = true
        OnlineHistoryRecorder(playbackController, onlineStore, environments, catalog, libraryStore, appScope, accountKey = { online.accountKey.value }).start()
    }
    /** The phone's battery, for the battery LED (D-33). */
    val battery: StateFlow<BatteryLevel?> = BatteryMonitor.levels(context).stateIn(appScope, SharingStarted.Eagerly, null)

    /** The startup chord and the Wheel's clicks (D-32). */
    val sounds = DeviceSounds(context)

    /** Music folders, for whichever library source reads from storage (D-32). */
    val musicFolders = RegistryMusicFolders(registry, appScope)

    /** The virtual device's power (D-26). A fresh process starts by booting; the activity coming
     *  and going doesn't reboot it. */
    val power = MutableStateFlow(Power.BOOTING)

    fun togglePower() {
        when (power.value) {
            Power.OFF -> power.value = Power.BOOTING
            Power.BOOTING, Power.ON -> {
                // Like the original: switching off pauses the music.
                playbackController.pause()
                power.value = Power.OFF
            }
        }
    }

    /** Any Wheel press wakes a switched-off device. */
    fun wake() {
        if (power.value == Power.OFF) power.value = Power.BOOTING
    }

    /** The mark appears: the startup chord, unless it's off or music is already playing. */
    fun onBootChime() {
        val playing = playbackController.snapshot.value.intent == PlayIntent.PLAY
        if (deviceSettings.startupSound.value && !playing) sounds.playChord()
    }

    fun onBootFinished() {
        if (power.value == Power.BOOTING) power.value = Power.ON
    }

    private val lyricsHttp = app.podium.core.lyrics.UrlConnectionLyricsHttp(LYRICS_USER_AGENT)

    /**
     * The lyrics libraries (D-116), as AETHER and BitChord ask them: those that time words first (Apple's
     * timings through lrc.red, BiniLyrics and BetterLyrics, then LyricsPlus and Unison), then those that
     * time lines (LRCLIB, KuGou). All are asked at once and the best answer kept.
     */
    private val lyricsLibraries: List<app.podium.core.lyrics.LyricsProvider> = listOf(
        app.podium.core.lyrics.LrcRed(lyricsHttp),
        app.podium.core.lyrics.BiniLyrics(lyricsHttp),
        app.podium.core.lyrics.BetterLyrics(lyricsHttp),
        app.podium.core.lyrics.LyricsPlus(lyricsHttp),
        app.podium.core.lyrics.Unison(lyricsHttp),
        app.podium.core.lyrics.LrclibProvider(lyricsHttp),
        app.podium.core.lyrics.KuGou(lyricsHttp),
    )

    /** Every library, in the order its answer is preferred, for Settings ▸ Lyrics libraries. */
    val lyricsLibraryChoices = lyricsLibraries.map { app.podium.feature.settings.LyricsLibraryChoice(it.id, it.attribution.name) }

    /**
     * Lyrics (LYRICS_ARCHITECTURE.md): the libraries above by the song's metadata, only with the
     * listener's consent (D-11) and only those left on (D-116), kept in the app's cache directory.
     */
    val lyrics = app.podium.core.lyrics.LyricsRepository(
        provider = app.podium.core.lyrics.LyricsChain({ lyricsLibraries.filter { it.id !in deviceSettings.lyricsLibrariesOff.value } }),
        cache = app.podium.core.lyrics.FileLyricsCache(java.io.File(context.cacheDir, "lyrics")),
        consent = { deviceSettings.onlineLyrics.value },
    )

    /**
     * Debug builds: lyrics answered on the device instead of by the service (device tests of the lyric
     * screen with the generated test tones and invented words, never the listener's own songs).
     */
    val debugLyrics = MutableStateFlow<((app.podium.core.lyrics.LyricsRequest) -> app.podium.core.lyrics.LyricsResult?)?>(null)

    val lyricsGateway = object : app.podium.feature.nowplaying.LyricsGateway {
        override val attribution get() = lyrics.attribution
        override val sentTo: String get() {
            val on = lyricsLibraries.filter { it.id !in deviceSettings.lyricsLibrariesOff.value }
            return if (on.size == 1) on[0].attribution.name else "the lyrics libraries chosen in Settings"
        }
        override suspend fun lyrics(request: app.podium.core.lyrics.LyricsRequest) =
            debugLyrics.value?.invoke(request) ?: this@AppGraph.lyrics.lyrics(request)
        override fun allow() = deviceSettings.setOnlineLyrics(true)
    }

    /** The display's background picture, read from the URI the listener chose (D-41). */
    val displayImages = DisplayImages(context, appScope)

    /** Podium's own player — Media3 MediaController to the PlaybackService. Main thread only. */
    val localPlayback by lazy { MediaControllerPlaybackController(context, appScope) }

    /**
     * The UI's PlaybackController: Podium's own player for music it plays itself, the official app for
     * YouTube Music — one owner at a time, hard cuts between them, the local queue never touched by
     * remote playback (YOUTUBE_MUSIC_ARCHITECTURE §8.3). Main thread only.
     */
    val playbackController by lazy { OwnerAwarePlaybackController(localPlayback, remotePlayback, catalog, registry, appScope) }
    val volume by lazy { SystemVolumeController(context) }

    /** How what Podium's own player plays sounds, measured in its audio path (D-82, D-83). */
    val audioMeter = app.podium.player.service.AudioMeter()

    /**
     * What the lyrics move with (D-82, D-83): the meter while Podium's own player has the music;
     * nothing while another app plays it, so its record of an earlier song never moves another song's
     * words or orb.
     */
    val audioPulse = object : app.podium.player.api.AudioPulse {
        private val remote get() = playbackController.owner.value == OwnerAwarePlaybackController.Owner.REMOTE
        override fun bassAt(positionMs: Long): Float = if (remote) -1f else audioMeter.bassAt(positionMs)
        override fun levelsAt(positionMs: Long, out: FloatArray): Boolean = !remote && audioMeter.levelsAt(positionMs, out)
        override fun listen(): AutoCloseable = audioMeter.listen()
    }

    /** Debug builds: open (true) or close (false) Podium's space from adb (device tests, D-54). */
    val debugSpace = MutableStateFlow<Boolean?>(null)

    /** The listener's stickers and where they're stuck (D-55): files in the app's own storage. */
    val stickers by lazy { app.podium.stickers.StickerStore(java.io.File(context.filesDir, "stickers")) }

    /** Finds a picture's subject on the phone (D-55); the model loads on first use. */
    val cutter by lazy { app.podium.stickers.SubjectCutter(context) }

    /** Whether the hands-on guide was finished or skipped (D-57). */
    val guide by lazy { app.podium.guide.GuideStore(context) }

    /** Debug builds: make a sticker from this picture (device tests, without the photo picker). */
    val debugStickerSource = MutableStateFlow<android.net.Uri?>(null)

    /** Debug builds: start the hands-on guide (true) as on a first launch. */
    val debugGuide = MutableStateFlow(false)

    /** Debug builds: open a screen ("lyrics", "now-playing", "home", "songs") from adb. */
    val debugOpen = MutableStateFlow<String?>(null)

    /** Debug builds: open the space and arrange stickers. */
    val debugArrange = MutableStateFlow(false)

    /**
     * Turn off Podium (D-56): the music stops and everything is kept (stickers written, the
     * player's place saved as it pauses); the caller then closes the app.
     */
    fun prepareToTurnOff() {
        playbackController.pause()
        stickers.flush()
        localPlayback.release()
    }

    /** Where the music is heard and whether it's muted, for the status bar (D-52). */
    val audioOutput by lazy { app.podium.player.service.AudioOutputMonitor(context) }

    private var musicAccess = localSource.hasPermission()

    /** The user granted or revoked a runtime permission (e.g. music access). */
    fun onPermissionsChanged() {
        musicAccess = localSource.hasPermission()
        localSource.onPermissionChanged()
    }

    /** Cheap check on resume; rescans only when access actually changed. */
    fun recheckPermissions() {
        if (localSource.hasPermission() != musicAccess) onPermissionsChanged()
    }

    val playbackDependencies = object : PlaybackDependencies {
        override val registry = this@AppGraph.registry
        override val health = this@AppGraph.health
        override val resolver = this@AppGraph.resolver
        override val catalog = this@AppGraph.catalog
        override val artwork = this@AppGraph.artwork
        override val clock = this@AppGraph.clock
        override val queueStore = this@AppGraph.queueStore
        override val autoplay = this@AppGraph.autoplaySettings
        override val effects = this@AppGraph.deviceSettings.effects
        override val sleepTimer = this@AppGraph.sleepTimer
        override val audioMeter = this@AppGraph.audioMeter
        override val recommendations = this@AppGraph.recommendations
        override val equivalence = this@AppGraph.equivalence
        override val streamProviders = this@AppGraph.customSources
        override val streamCache by lazy { app.podium.player.service.StreamCache.create(context) }
        override val networkChanges get() = app.podium.player.service.NetworkChanges.of(context)
        override suspend fun playedSince(sinceMillis: Long) = onlineStore.playedSince(sinceMillis)

        override fun sessionActivity(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}

enum class Power { OFF, BOOTING, ON }

/** LRCLIB asks clients to name themselves. */
private val PODIUM_USER_AGENT = "Podium/${BuildConfig.VERSION_NAME} (Android music player)"
private val LYRICS_USER_AGENT = PODIUM_USER_AGENT
