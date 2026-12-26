package com.fireiptv.feature.settings.phone

import android.content.Context
import android.net.ConnectivityManager
import com.fireiptv.core.data.di.ApplicationScope
import com.fireiptv.core.log.AppLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.net.Inet4Address
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

sealed interface PhoneControlState {
    data object Stopped : PhoneControlState
    /** The page is at [url]; the QR code holds it. */
    data class Ready(val url: String) : PhoneControlState
    data class Failed(val message: String) : PhoneControlState
}

/** Something the phone changed, in words for the TV; [playlistSaved] when it added or edited a playlist. */
data class PhoneChange(val text: String, val playlistSaved: Boolean)

/**
 * The phone page's server for the whole app: the phone screen [start]s it, and it
 * keeps answering on every screen until the app leaves the screen ([stop], from the activity).
 * The key stays the same for the app's life, so a phone that scanned it works again when the
 * phone screen is opened after the app was in the background.
 */
@Singleton
class PhoneControl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val scope: CoroutineScope,
    private val api: PhoneApi,
    private val log: AppLog,
) {
    private val key = newKey()
    private val _state = MutableStateFlow<PhoneControlState>(PhoneControlState.Stopped)
    private val _lastChange = MutableStateFlow<String?>(null)
    private val _changes = MutableSharedFlow<PhoneChange>(extraBufferCapacity = CHANGES_BUFFER)

    val state: StateFlow<PhoneControlState> = _state.asStateFlow()

    /** The last thing the phone changed, or why a request failed, for the phone screen. */
    val lastChange: StateFlow<String?> = _lastChange.asStateFlow()

    /** Each change the phone makes, as it happens, for a notice on the other screens. */
    val changes: SharedFlow<PhoneChange> = _changes.asSharedFlow()

    private val server = PhoneHttpServer(
        handle = { request ->
            api.handle(request, key) { change ->
                _lastChange.value = change.text
                _changes.tryEmit(change)
            }
        },
        onFailure = { message ->
            log.error(message)
            _lastChange.value = message
        },
    )

    fun start() {
        if (_state.value is PhoneControlState.Ready) return
        val address = lanAddress(context)
        if (address == null) {
            _state.value = PhoneControlState.Failed(
                "The TV isn't connected to a network. Connect it to Wi-Fi or Ethernet, then open this screen again.",
            )
            return
        }
        _state.value = try {
            server.start(scope, PORT)
            PhoneControlState.Ready("http://${address.hostAddress}:$PORT/?k=$key")
        } catch (e: IOException) {
            log.error("Phone server could not listen on port $PORT: ${e.message}")
            PhoneControlState.Failed("Port $PORT on the TV is taken by another app (${e.message}). Close that app and open this screen again.")
        }
    }

    fun stop() {
        server.stop()
        _state.value = PhoneControlState.Stopped
    }

    private companion object {
        const val PORT = 8642
        const val KEY_LENGTH = 6
        const val CHANGES_BUFFER = 8

        // No 0/o, 1/l/i: the link may be typed by hand.
        const val KEY_CHARS = "abcdefghjkmnpqrstuvwxyz23456789"

        fun newKey(): String {
            val random = SecureRandom()
            return String(CharArray(KEY_LENGTH) { KEY_CHARS[random.nextInt(KEY_CHARS.length)] })
        }

        /** The TV's IPv4 address on its current network (Wi-Fi or Ethernet), or null when it has none. */
        fun lanAddress(context: Context): Inet4Address? {
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            val link = connectivity.getLinkProperties(connectivity.activeNetwork) ?: return null
            return link.linkAddresses.map { it.address }.filterIsInstance<Inet4Address>().firstOrNull { !it.isLoopbackAddress }
        }
    }
}
