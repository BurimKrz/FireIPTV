package com.fireiptv.player

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.tv.material3.Surface
import com.fireiptv.core.data.channel.ChannelList
import com.fireiptv.core.data.playlist.PlaylistRepository
import com.fireiptv.core.data.settings.SettingsRepository
import com.fireiptv.core.data.update.UpdateRepository
import com.fireiptv.core.data.usage.DataUsageRepository
import com.fireiptv.core.ui.FireTheme
import com.fireiptv.core.ui.LocalLogosEnabled
import com.fireiptv.feature.browse.BrowseScreen
import com.fireiptv.feature.browse.search.SearchScreen
import com.fireiptv.feature.player.PlayerScreen
import com.fireiptv.feature.player.PlayerViewModel
import com.fireiptv.feature.settings.account.AccountScreen
import com.fireiptv.feature.settings.groups.GroupsScreen
import com.fireiptv.feature.settings.hidden.HiddenChannelsScreen
import com.fireiptv.feature.settings.home.SettingsScreen
import com.fireiptv.feature.settings.log.LogScreen
import com.fireiptv.feature.settings.phone.PhoneControl
import com.fireiptv.feature.settings.phone.PhoneControlScreen
import com.fireiptv.feature.settings.playlists.AddPlaylistScreen
import com.fireiptv.feature.settings.playlists.EditPlaylistScreen
import com.fireiptv.feature.settings.playlists.EditPlaylistViewModel
import com.fireiptv.feature.settings.playlists.PlaylistsScreen
import com.fireiptv.feature.settings.playlists.WelcomeContent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var playlistRepository: PlaylistRepository
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var updateRepository: UpdateRepository
    @Inject lateinit var dataUsage: DataUsageRepository
    @Inject lateinit var phoneControl: PhoneControl

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Typing a long URL with a remote is painful, so it can be sent over adb:
        // adb shell am start -n com.fireiptv.player/.MainActivity --es playlist_url "http://..."
        val prefillUrl = intent.getStringExtra(EXTRA_PLAYLIST_URL)

        // The data counter reads the system's byte count while the app is on screen; nothing downloads otherwise.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    dataUsage.sample()
                    delay(DATA_SAMPLE_MS)
                }
            }
        }

        setContent {
            FireTheme {
                val logosEnabled by settingsRepository.logosEnabled.collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalLogosEnabled provides logosEnabled) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        AppNavigation(phoneControl, prefillUrl)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // At most one small request a day; nothing is downloaded until the user asks.
        updateRepository.checkIfDue()
        // A playlist goes stale (new, moved or renamed channels): reload it as often as Settings says.
        playlistRepository.refreshIfDue()
    }

    override fun onStop() {
        dataUsage.sampleSoon()
        // The phone page answers only while the app is on the TV screen.
        phoneControl.stop()
        super.onStop()
    }

    companion object {
        const val EXTRA_PLAYLIST_URL = "playlist_url"
        private const val DATA_SAMPLE_MS = 60_000L
    }
}

private object Routes {
    const val BROWSE = "browse"
    const val PLAYLISTS = "playlists"
    const val ADD_PLAYLIST = "playlists/add"
    const val EDIT_PLAYLIST = "playlists/edit/{${EditPlaylistViewModel.ARG_PLAYLIST_ID}}"

    fun editPlaylist(id: Long) = "playlists/edit/$id"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val GROUPS = "settings/groups"
    const val HIDDEN_CHANNELS = "settings/hidden"
    const val ACCOUNT = "settings/account"
    const val LOG = "settings/log"
    const val PHONE_CONTROL = "settings/phone"
    const val PLAYER = "player/{${PlayerViewModel.ARG_CHANNEL_ID}}?list={${PlayerViewModel.ARG_LIST}}"

    fun player(channelId: Long, list: ChannelList) = "player/$channelId?list=${list.encode()}"
}

@Composable
private fun AppNavigation(phoneControl: PhoneControl, prefillUrl: String?) {
    // Home welcomes a first-time user itself; only a link sent over adb goes straight to the form.
    val start = if (prefillUrl != null) Routes.ADD_PLAYLIST else Routes.BROWSE

    val navController = rememberNavController()
    // Home fills in while an import runs; Back from there leaves the app.
    val goHome = {
        navController.navigate(Routes.BROWSE) {
            popUpTo(navController.graph.id) { inclusive = true }
            launchSingleTop = true
        }
    }
    val context = LocalContext.current
    LaunchedEffect(navController) {
        phoneControl.changes.collect { change ->
            val route = navController.currentDestination?.route
            // The phone did what these screens were opened for. From Settings the phone screen stays.
            val finished = change.playlistSaved && when (route) {
                Routes.ADD_PLAYLIST, Routes.EDIT_PLAYLIST -> true
                Routes.PHONE_CONTROL -> navController.previousBackStackEntry?.destination?.route != Routes.SETTINGS
                else -> false
            }
            if (finished) goHome()
            // The phone screen shows it already.
            if (finished || route != Routes.PHONE_CONTROL) {
                Toast.makeText(context, change.text, Toast.LENGTH_SHORT).show()
            }
        }
    }
    NavHost(navController, startDestination = start) {
        composable(Routes.BROWSE) {
            BrowseScreen(
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenSearch = { navController.navigate(Routes.SEARCH) },
                onAddPlaylist = { navController.navigate(Routes.ADD_PLAYLIST) },
                onEditPlaylists = { navController.navigate(Routes.PLAYLISTS) },
                onPlayChannel = { channelId, list -> navController.navigate(Routes.player(channelId, list)) },
                noPlaylist = {
                    WelcomeContent(
                        onUsePhone = { navController.navigate(Routes.PHONE_CONTROL) },
                        onUseRemote = { navController.navigate(Routes.ADD_PLAYLIST) },
                    )
                },
            )
        }
        composable(
            Routes.PLAYER,
            arguments = listOf(
                navArgument(PlayerViewModel.ARG_CHANNEL_ID) { type = NavType.LongType },
                navArgument(PlayerViewModel.ARG_LIST) {
                    type = NavType.StringType
                    defaultValue = ChannelList.All.encode()
                },
            ),
        ) {
            PlayerScreen()
        }
        composable(Routes.SEARCH) {
            SearchScreen(onPlayChannel = { channelId, list -> navController.navigate(Routes.player(channelId, list)) })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onOpenPlaylists = { navController.navigate(Routes.PLAYLISTS) },
                onOpenGroups = { navController.navigate(Routes.GROUPS) },
                onOpenHiddenChannels = { navController.navigate(Routes.HIDDEN_CHANNELS) },
                onOpenAccount = { navController.navigate(Routes.ACCOUNT) },
                onOpenLog = { navController.navigate(Routes.LOG) },
                onOpenPhoneControl = { navController.navigate(Routes.PHONE_CONTROL) },
                appVersion = BuildConfig.VERSION_NAME,
            )
        }
        composable(Routes.GROUPS) {
            GroupsScreen()
        }
        composable(Routes.HIDDEN_CHANNELS) {
            HiddenChannelsScreen()
        }
        composable(Routes.ACCOUNT) {
            AccountScreen()
        }
        composable(Routes.LOG) {
            LogScreen()
        }
        composable(Routes.PHONE_CONTROL) {
            PhoneControlScreen()
        }
        composable(Routes.PLAYLISTS) {
            PlaylistsScreen(
                onAddPlaylist = { navController.navigate(Routes.ADD_PLAYLIST) },
                onEditPlaylist = { navController.navigate(Routes.editPlaylist(it)) },
            )
        }
        composable(
            Routes.EDIT_PLAYLIST,
            arguments = listOf(navArgument(EditPlaylistViewModel.ARG_PLAYLIST_ID) { type = NavType.LongType }),
        ) {
            EditPlaylistScreen(
                onDone = { navController.popBackStack() },
                onUsePhone = { navController.navigate(Routes.PHONE_CONTROL) },
            )
        }
        composable(Routes.ADD_PLAYLIST) {
            AddPlaylistScreen(
                prefillUrl = prefillUrl,
                onAdded = goHome,
                onUsePhone = { navController.navigate(Routes.PHONE_CONTROL) },
            )
        }
    }
}
