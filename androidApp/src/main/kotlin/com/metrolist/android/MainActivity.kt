package com.metrolist.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.metrolist.android.deviceconnect.AndroidDeviceConnect
import com.metrolist.android.listentogether.AndroidListenTogetherManager
import com.metrolist.android.locale.AppLocale
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.playback.playbackAudioQuality
import com.metrolist.android.playback.prefetchIncomingAudio
import com.metrolist.android.playback.resolveIncomingPlaybackSong
import com.metrolist.android.playback.toAndroidContentHints
import com.metrolist.android.ui.IncomingDestination
import com.metrolist.android.ui.toIncomingDestination
import com.metrolist.android.utils.CrashHandler
import com.metrolist.android.yume.YumeApp
import com.metrolist.android.yume.YumeLegacyLibraryDialog
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.ui.LocalIsInPipMode
import com.metrolist.shared.youtube.playback.AndroidTokenProvider
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import com.metrolist.shared.youtube.playback.StreamResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get

class MainActivity : ComponentActivity() {
    companion object {
        const val ACTION_SEARCH = "com.metrolist.music.action.SEARCH"
        const val ACTION_PLAYLIST_IMPORT = "com.metrolist.music.action.PLAYLIST_IMPORT"
        const val EXTRA_IMPORT_RESULT_MESSAGE = "import_result_message"
        const val ACTION_DOWNLOADS = "com.metrolist.music.action.DOWNLOADS"
        const val ACTION_LISTEN_TOGETHER = "com.metrolist.music.action.LISTEN_TOGETHER"
        const val ACTION_LIBRARY = "com.metrolist.music.action.LIBRARY"
        const val ACTION_UPDATES = "com.metrolist.music.action.UPDATES"
        const val EXTRA_UPDATE_INSTALL_ERROR = "update_install_error"
        const val EXTRA_UPDATE_INSTALL_ATTEMPT = "update_install_attempt"
        const val ACTION_LOGIN = "com.metrolist.music.action.LOGIN"
        const val ACTION_BACKUP_RESTORE = "com.metrolist.music.action.BACKUP_RESTORE"
        const val ACTION_RECOGNITION = "com.metrolist.music.action.RECOGNITION"
        const val ACTION_LASTFM = "com.metrolist.music.action.LASTFM"
        const val ACTION_OPEN_WIDGET_TARGET = "com.metrolist.music.action.OPEN_WIDGET_TARGET"
        const val EXTRA_WIDGET_TARGET_TYPE = "widget_target_type"
        const val EXTRA_WIDGET_TARGET_ID = "widget_target_id"
    }

    override fun attachBaseContext(newBase: Context) {
        val recovery = (newBase.applicationContext as App).recovery
        var context = newBase
        recovery.run { context = AppLocale.wrap(newBase) }
        super.attachBaseContext(context)
    }

    private val incomingIntentState = mutableStateOf<Intent?>(null)
    private var incomingPlaybackSong: Deferred<SongItem>? = null
    private val isInPipModeState = mutableStateOf(false)
    private lateinit var startupPresentation: StartupPresentation
    private var startupTraceOpen = false

    // Startup tracing must work before the debug Timber tree is installed.
    @SuppressLint("LogNotTimber")
    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as App
        val recovery = app.recovery
        val startedAt = SystemClock.elapsedRealtime()
        startupPresentation = StartupPresentation()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Trace.beginAsyncSection("Metrolist.startup.firstFrame", hashCode())
            startupTraceOpen = true
        }
        var splashReleased = false
        try {
            installSplashScreen().setKeepOnScreenCondition {
                val now = SystemClock.elapsedRealtime()
                val keep = startupPresentation.keepSplash(app.startup.isReady, recovery.isRecovering, app.restoringBackup)
                if (!keep && !splashReleased) {
                    splashReleased = true
                    endStartupTrace()
                    Log.i(
                        "MetrolistStartup",
                        "splash released elapsedMs=${now - startedAt} " +
                            "recovery=${recovery.isRecovering} restore=${app.restoringBackup}",
                    )
                }
                keep
            }
        } catch (error: Throwable) {
            recovery.capture(error)
        }
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            recovery.report.collect { id -> if (id != null) showStartupRecovery() }
        }
        recovery.run { initializeActivity(savedInstanceState) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) showStartupRecovery()
    }

    private fun showStartupRecovery() {
        val id = (application as App).recovery.claimReport(window.decorView.hasWindowFocus()) ?: return
        CrashHandler.launch(this, id, terminateAfterHandoff = true)
        finish()
    }

    private fun initializeActivity(savedInstanceState: Bundle?) {
        val app = application as App
        val waitingForRestore = app.restoringBackup

        @Suppress("DEPRECATION")
        val pendingIntent =
            if (savedInstanceState?.containsKey("incomingIntent") == true) {
                savedInstanceState.getParcelable<Intent>("incomingIntent")
            } else {
                intent
            }
        incomingIntentState.value = pendingIntent
        setIntent(pendingIntent ?: Intent(this, MainActivity::class.java))
        isInPipModeState.value = isInPictureInPictureMode
        WindowCompat.enableEdgeToEdge(window)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        if (waitingForRestore) {
            setContent {
                MaterialTheme {
                    Surface(Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                        ) {
                            @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                            CircularWavyProgressIndicator()
                            Text(stringResource(R.string.restore_in_progress))
                        }
                    }
                }
            }
        }
        // Main.immediate can deadlock Compose resource loading inside the startup completion event loop.
        lifecycleScope.launch(Dispatchers.Main) {
            if (!awaitStartup()) return@launch
            app.recovery.run {
                if (waitingForRestore) {
                    recreate()
                    return@run
                }
                if (!app.onboardingManager.isComplete && !app.hadLegacyInstallationAtStartup) {
                    Settings.shared.volume = 1f
                    app.completeOnboarding()
                }
                prepareIncomingPlayback()
                showContent()
            }
        }
    }

    private fun prepareIncomingPlayback() {
        if (!(application as App).onboardingManager.isComplete) return
        val destination = incomingIntentState.value?.toIncomingDestination() as? IncomingDestination.PlayVideo ?: return
        AppLocale.applyContentRegion(this)
        lifecycleScope.launch {
            (get<TokenProvider>() as? AndroidTokenProvider)?.prewarm()
        }
        get<PlayerConnection>().ensureConnected()
        incomingPlaybackSong =
            lifecycleScope.async(Dispatchers.IO) {
                val song =
                    resolveIncomingPlaybackSong(
                        videoId = destination.videoId,
                        fallbackArtist = getString(R.string.youtube_music),
                        loadMetadata = GlobalYouTubeRepository.instance::getSongMetadata,
                        loadPlayerInformation = GlobalYouTubeRepository.instance::getSongPlayerInformation,
                    )
                prefetchIncomingAudio(
                    song = song,
                    wantVideo = Settings.shared.videoViewerVisible,
                    canPlayLocally =
                        PlaybackNetworkStateStore.current.connected &&
                            !AndroidListenTogetherManager.isGuestPlaybackLocked && !AndroidDeviceConnect.manager.remote.isActive,
                ) { source ->
                    get<StreamResolver>().resolve(
                        source.id,
                        source.toAndroidContentHints(wantVideo = false),
                        playbackAudioQuality(),
                        sourceSong = source,
                    )
                }
                song
            }
    }

    private fun showContent() {
        val app = application as App
        setContent {
            CompositionLocalProvider(
                LocalIsInPipMode provides isInPipModeState.value,
            ) {
                var libraryReady by remember { mutableStateOf(app.onboardingManager.isComplete) }
                Box(Modifier.fillMaxSize().onGloballyPositioned { startupPresentation.contentLaidOut = true }) {
                    YumeApp(
                        incoming = incomingIntentState.value.takeIf { libraryReady },
                        preparedSong = incomingPlaybackSong,
                        onIntentConsumed = { consumed ->
                            if (incomingIntentState.value === consumed) {
                                incomingIntentState.value = null
                                setIntent(Intent(this@MainActivity, MainActivity::class.java))
                            }
                        },
                    )
                    if (!libraryReady) {
                        YumeLegacyLibraryDialog(app.legacyInstallMigration) {
                            app.completeOnboarding()
                            libraryReady = true
                            prepareIncomingPlayback()
                        }
                    }
                }
            }
        }
    }

    private fun endStartupTrace() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && startupTraceOpen) {
            Trace.endAsyncSection("Metrolist.startup.firstFrame", hashCode())
            startupTraceOpen = false
        }
    }

    override fun onDestroy() {
        endStartupTrace()
        super.onDestroy()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState.value = isInPictureInPictureMode
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putParcelable("incomingIntent", incomingIntentState.value)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incomingPlaybackSong?.cancel()
        incomingPlaybackSong = null
        setIntent(intent)
        incomingIntentState.value = intent
    }

    private suspend fun awaitStartup(): Boolean {
        val app = application as App
        if (app.recovery.isRecovering) return false
        return try {
            app.startup.await()
            !app.recovery.isRecovering
        } catch (error: Throwable) {
            if (error !is CancellationException) app.recovery.capture(error)
            false
        }
    }
}
