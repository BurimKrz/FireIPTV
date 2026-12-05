package com.fireiptv.feature.settings.phone

import android.content.Context
import com.fireiptv.core.data.channel.ChannelRepository
import com.fireiptv.core.data.db.FavoriteEntity
import com.fireiptv.core.data.playlist.ImportOutcome
import com.fireiptv.core.data.playlist.ImportState
import com.fireiptv.core.data.playlist.PlaylistRepository
import com.fireiptv.feature.settings.playlists.XtreamForm
import com.fireiptv.feature.settings.playlists.checkXtreamForm
import com.fireiptv.feature.settings.playlists.m3uUrlError
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.security.MessageDigest
import javax.inject.Inject

/**
 * What the phone page can do, as JSON over [PhoneHttpServer]: read the playlists, groups and
 * favourites of the playlist on home, add a playlist, hide or show groups, and put favourites in a
 * new order. Every /api/ request carries the screen's key in an `X-Key` header. Stream links
 * hold the provider login, so they never leave the TV: favourites go out under a hash of theirs.
 */
class PhoneApi @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playlists: PlaylistRepository,
    private val channels: ChannelRepository,
) {
    private val page: ByteArray by lazy { context.assets.open(PAGE_ASSET).use { it.readBytes() } }

    /** Answers [request]; [onChange] hears what the phone changed, in words for the TV screen. */
    suspend fun handle(request: HttpRequest, key: String, onChange: (String) -> Unit): HttpResponse {
        if (request.method == "GET" && request.path == "/") return HttpResponse(200, "text/html; charset=utf-8", page)
        if (!request.path.startsWith("/api/")) throw HttpError(404, "Not found: ${request.path}")
        val sent = request.headers["x-key"].orEmpty().toByteArray()
        if (!MessageDigest.isEqual(sent, key.toByteArray())) {
            throw HttpError(403, "This link is out of date. Open Settings → Control from phone on the TV and scan the code again.")
        }
        return when ("${request.method} ${request.path}") {
            "GET /api/state" -> json(200, state())
            "POST /api/playlists" -> addPlaylist(body(request), onChange)
            "POST /api/groups/hidden" -> setGroupHidden(body(request), onChange)
            "POST /api/groups/all-hidden" -> setAllGroupsHidden(body(request), onChange)
            "POST /api/favourites/order" -> orderFavourites(body(request), onChange)
            else -> throw HttpError(404, "Not found: ${request.method} ${request.path}")
        }
    }

    private suspend fun state(): JSONObject {
        val all = playlists.playlists.first()
        val active = playlists.activePlaylist.first()
        val groups = active?.let { channels.groupSettings(it.id).first() }.orEmpty()
        val favourites = active?.let { channels.shownFavorites(it.id) }.orEmpty()
        return JSONObject()
            .put("onHome", active?.name ?: JSONObject.NULL)
            .put(
                "playlists",
                JSONArray(
                    all.map {
                        JSONObject().put("name", it.name).put("channels", it.channelCount).put("onHome", it.id == active?.id)
                    },
                ),
            )
            .put(
                "groups",
                JSONArray(
                    groups.map {
                        JSONObject().put("id", it.id).put("title", it.title).put("channels", it.channelCount).put("hidden", it.hidden)
                    },
                ),
            )
            .put("favourites", JSONArray(favourites.map { JSONObject().put("key", favouriteKey(it)).put("name", it.name) }))
            .put("import", importText(playlists.importState.value) ?: JSONObject.NULL)
    }

    private suspend fun addPlaylist(body: JSONObject, onChange: (String) -> Unit): HttpResponse {
        when (val type = field { body.getString("type") }) {
            "xtream" -> when (
                val form = checkXtreamForm(
                    server = field { body.getString("server") },
                    username = field { body.getString("username") },
                    password = field { body.getString("password") },
                )
            ) {
                is XtreamForm.Valid -> playlists.addPlaylist(name = "", url = form.url)
                is XtreamForm.Invalid -> return fieldErrors(
                    "server" to form.errors.server,
                    "username" to form.errors.username,
                    "password" to form.errors.password,
                )
            }
            "m3u" -> {
                val url = field { body.getString("url") }
                m3uUrlError(url)?.let { return fieldErrors("url" to it) }
                playlists.addPlaylist(name = field { body.getString("name") }.trim(), url = url.trim())
            }
            else -> throw HttpError(400, "Unknown playlist type: $type")
        }
        onChange("Playlist added from the phone; its channels are loading.")
        return json(200, state())
    }

    private suspend fun setGroupHidden(body: JSONObject, onChange: (String) -> Unit): HttpResponse {
        val id = field { body.getLong("id") }
        val hidden = field { body.getBoolean("hidden") }
        val group = activeGroups().firstOrNull { it.id == id }
            ?: throw HttpError(409, "That group is gone: the playlist was refreshed. The list has been reloaded.")
        channels.setGroupHidden(id, hidden)
        onChange("${if (hidden) "Hidden" else "Shown"} from the phone: ${group.title}")
        return json(200, state())
    }

    private suspend fun setAllGroupsHidden(body: JSONObject, onChange: (String) -> Unit): HttpResponse {
        val hidden = field { body.getBoolean("hidden") }
        val playlistId = activePlaylistId()
        channels.setAllGroupsHidden(playlistId, hidden)
        onChange(if (hidden) "All groups hidden from the phone" else "All groups shown from the phone")
        return json(200, state())
    }

    private suspend fun orderFavourites(body: JSONObject, onChange: (String) -> Unit): HttpResponse {
        val keys = field { body.getJSONArray("keys").let { array -> List(array.length()) { array.getString(it) } } }
        val playlistId = activePlaylistId()
        val byKey = channels.shownFavorites(playlistId).associateBy { favouriteKey(it) }
        val urls = keys.map { byKey[it]?.streamUrl ?: throw HttpError(409, STALE_FAVOURITES) }
        if (!channels.reorderFavorites(playlistId, urls)) throw HttpError(409, STALE_FAVOURITES)
        onChange("Favourites put in a new order from the phone")
        return json(200, state())
    }

    private suspend fun activePlaylistId(): Long =
        playlists.activePlaylist.first()?.id ?: throw HttpError(409, "There is no playlist on the TV yet. Add one first.")

    private suspend fun activeGroups() = channels.groupSettings(activePlaylistId()).first()

    private fun importText(state: ImportState): JSONObject? = when (state) {
        ImportState.Idle -> null
        is ImportState.Running -> JSONObject()
            .put("running", true)
            .put("text", "${state.playlistName}: loading channels… ${"%,d".format(state.progress?.channels ?: 0)} so far")
        is ImportState.Done -> JSONObject().put("running", false).put(
            "text",
            when (val outcome = state.outcome) {
                is ImportOutcome.Imported -> "${state.playlistName}: ${"%,d".format(outcome.channels)} channels in ${outcome.groups} groups"
                ImportOutcome.NotModified -> "${state.playlistName} is already up to date"
            },
        )
        is ImportState.Failed -> JSONObject().put("running", false).put("text", "${state.playlistName} failed to load: ${state.message}")
    }

    private fun body(request: HttpRequest): JSONObject = field { JSONObject(request.body) }

    /** Reads a request field; a missing or mistyped one is the phone's mistake, so a 400. */
    private inline fun <T> field(read: () -> T): T = try {
        read()
    } catch (e: JSONException) {
        throw HttpError(400, "Bad request: ${e.message}")
    }

    private fun fieldErrors(vararg errors: Pair<String, String?>): HttpResponse {
        val fields = JSONObject()
        errors.forEach { (name, message) -> if (message != null) fields.put(name, message) }
        return json(400, JSONObject().put("errors", fields))
    }

    private fun json(status: Int, body: JSONObject) =
        HttpResponse(status, "application/json; charset=utf-8", body.toString().toByteArray(Charsets.UTF_8))

    /** A favourite's name on the phone: a hash of its stream link, which holds the login. */
    private fun favouriteKey(favorite: FavoriteEntity): String =
        MessageDigest.getInstance("SHA-256").digest(favorite.streamUrl.toByteArray())
            .take(KEY_BYTES).joinToString("") { "%02x".format(it) }

    private companion object {
        const val PAGE_ASSET = "phone/index.html"
        const val KEY_BYTES = 12
        const val STALE_FAVOURITES = "Favourites changed on the TV. The list has been reloaded: try again."
    }
}
