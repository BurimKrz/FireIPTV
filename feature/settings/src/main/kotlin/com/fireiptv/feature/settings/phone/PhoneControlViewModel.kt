package com.fireiptv.feature.settings.phone

import android.content.Context
import android.net.ConnectivityManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fireiptv.core.log.AppLog
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.net.Inet4Address
import java.security.SecureRandom
import javax.inject.Inject

sealed interface PhoneControlState {
    data object Stopped : PhoneControlState
    /** The page is at [url]; the QR code holds it. */
    data class Ready(val url: String) : PhoneControlState
    data class Failed(val message: String) : PhoneControlState
}

/**
 * Runs the phone page's server while the screen is on show: [start] when it appears, [stop] when
 * it goes. The key stays the same for the screen's life, so a phone that scanned it keeps working
 * after the TV app comes back from the background.
 */
@HiltViewModel
class PhoneControlViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val api: PhoneApi,
    private val log: AppLog,
) : ViewModel() {

    private val key = newKey()
    private val _state = MutableStateFlow<PhoneControlState>(PhoneControlState.Stopped)
    private val _lastChange = MutableStateFlow<String?>(null)

    val state: StateFlow<PhoneControlState> = _state.asStateFlow()

    /** The last thing the phone changed, or why a request failed, for the TV screen. */
    val lastChange: StateFlow<String?> = _lastChange.asStateFlow()

    private val server = PhoneHttpServer(
        handle = { request -> api.handle(request, key) { _lastChange.value = it } },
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
            server.start(viewModelScope, PORT)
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

    override fun onCleared() {
        server.stop()
    }

    private companion object {
        const val PORT = 8642
        const val KEY_LENGTH = 6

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
