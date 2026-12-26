package com.fireiptv.feature.settings.playlists

import com.fireiptv.core.data.playlist.parseXtreamLogin
import com.fireiptv.core.data.playlist.xtreamPlaylistUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What is wrong with each field of an Xtream login; all null when it makes a playlist link. */
internal data class XtreamFormErrors(val server: String?, val username: String?, val password: String?)

/** The playlist link for a typed Xtream login, or the reason per field it isn't one. */
internal sealed interface XtreamForm {
    data class Valid(val url: String) : XtreamForm
    data class Invalid(val errors: XtreamFormErrors) : XtreamForm
}

/** Checks an Xtream login as typed on the TV or the phone; username and password lose stray spaces. */
internal fun checkXtreamForm(server: String, username: String, password: String): XtreamForm {
    val user = username.trim()
    val pass = password.trim()
    val url = xtreamPlaylistUrl(server, user, pass)
    if (url != null) return XtreamForm.Valid(url)
    return XtreamForm.Invalid(
        XtreamFormErrors(
            server = when {
                server.isBlank() -> "Enter the server, e.g. http://provider.com:8080"
                user.isNotEmpty() && pass.isNotEmpty() -> "That isn't a server address"
                else -> null
            },
            username = if (user.isEmpty()) "Enter the username" else null,
            password = if (pass.isEmpty()) "Enter the password" else null,
        ),
    )
}

/** Why a typed M3U link can't be a playlist, or null when it can. */
internal fun m3uUrlError(url: String): String? =
    if (url.trim().toHttpUrlOrNull() == null) "Enter an http:// or https:// playlist URL" else null

/** [saved] when [typed] holds the same login (the saved link may be a get.php one), so nothing reloads. */
internal fun keepSameLogin(saved: String, typed: String): String =
    if (parseXtreamLogin(saved) == parseXtreamLogin(typed)) saved else typed
