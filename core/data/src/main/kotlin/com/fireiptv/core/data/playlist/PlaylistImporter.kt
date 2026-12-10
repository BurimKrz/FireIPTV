package com.fireiptv.core.data.playlist

import android.os.Process
import android.util.JsonReader
import androidx.room.withTransaction
import com.fireiptv.core.data.db.ChannelEntity
import com.fireiptv.core.data.db.GroupEntity
import com.fireiptv.core.data.db.NewChannel
import com.fireiptv.core.data.db.PlayerDatabase
import com.fireiptv.core.data.db.PlaylistEntity
import com.fireiptv.core.data.playlist.xtream.XtreamAccount
import com.fireiptv.core.data.playlist.xtream.XtreamJson
import com.fireiptv.core.parser.m3u.M3uEntry
import com.fireiptv.core.parser.m3u.M3uParser
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import okio.BufferedSource
import okio.ByteString.Companion.decodeHex
import okio.ForwardingSource
import okio.GzipSource
import okio.Source
import okio.buffer
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.inject.Inject

data class ImportProgress(val bytesRead: Long, val totalBytes: Long, val channels: Int)

sealed interface ImportOutcome {
    data class Imported(
        val channels: Int,
        val groups: Int,
        val skippedLines: Int,
        /** Xtream movie and series entries, left out because v1 is live TV only. */
        val skippedVod: Int = 0,
    ) : ImportOutcome
    /** The playlist hasn't changed since the last sync: the server answered 304, or sent the same channels. */
    data object NotModified : ImportOutcome
}

class ImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Downloads a playlist and saves it in Room.
 *
 * Xtream `get.php` / `player_api.php` links go through the Xtream API, which returns live channels
 * only; anything else is read as M3U. The channels are read into memory on a low-priority thread,
 * then saved in one transaction: the screens query the channels again once, not after every
 * batch, a failed import leaves the old list intact, and a list that came back the same isn't
 * written at all. Slow TVs need all three to keep playing while a refresh runs.
 */
class PlaylistImporter @Inject constructor(
    private val db: PlayerDatabase,
    client: OkHttpClient,
) {
    // Xtream panels build get.php output before sending a byte (20 s+ seen on a real provider),
    // far past the 15 s read timeout the player uses. Same connection pool, longer wait.
    private val client = client.newBuilder().readTimeout(2, TimeUnit.MINUTES).build()

    private val playlistDao = db.playlistDao()
    private val groupDao = db.groupDao()
    private val channelDao = db.channelDao()

    suspend fun import(
        playlistId: Long,
        onProgress: suspend (ImportProgress) -> Unit = {},
    ): ImportOutcome = withContext(IMPORT_DISPATCHER) {
        val playlist = playlistDao.get(playlistId) ?: throw ImportException("Playlist $playlistId not found")
        val xtream = XtreamAccount.fromUrl(playlist.url)
        if (xtream != null) importXtream(playlist, xtream, onProgress) else importM3u(playlist, onProgress)
    }

    private suspend fun importM3u(playlist: PlaylistEntity, onProgress: suspend (ImportProgress) -> Unit): ImportOutcome {
        val imported = channelDao.count(playlist.id) > 0
        val request = Request.Builder().url(playlist.url).apply {
            playlist.userAgent?.let { header("User-Agent", it) }
            if (imported) {
                playlist.etag?.let { header("If-None-Match", it) }
                playlist.lastModified?.let { header("If-Modified-Since", it) }
            }
        }.build()

        return execute(request).use { response ->
            if (response.code == 304) {
                playlistDao.update(playlist.copy(lastSync = System.currentTimeMillis()))
                return ImportOutcome.NotModified
            }
            if (!response.isSuccessful) throw ImportException("Server answered HTTP ${response.code}")

            val body = response.body
            val counter = CountingSource(body.source())
            val source = counter.buffer().let { if (it.isGzip()) GzipSource(it).buffer() else it }
            var epgUrl: String? = null
            var skippedLines = 0

            val list = ChannelCollector(playlist.id, groupOrder = emptyMap())
            try {
                val result = M3uParser.parse(source, onHeader = { epgUrl = it.epgUrls.firstOrNull() }) { entry ->
                    when {
                        entry.isXtreamVod() -> list.skipVod()
                        isProviderAccountInfo(entry.groupTitle) || isProviderAccountInfo(entry.name) -> list.skipInfo()
                        else -> list.add(entry, groupKey = entry.groupTitle)
                    }
                    if (list.atProgressStep) onProgress(ImportProgress(counter.bytesRead, body.contentLength(), list.channels.size))
                }
                skippedLines = result.skippedLines
            } catch (e: IOException) {
                throw ImportException("Download failed: ${e.message}", e)
            }
            if (list.channels.isEmpty()) throw ImportException("No channels found. Is this an M3U playlist?")
            val changed = save(playlist, list) {
                copy(
                    epgUrl = epgUrl ?: this.epgUrl,
                    etag = response.header("ETag"),
                    lastModified = response.header("Last-Modified"),
                )
            }
            if (changed) {
                ImportOutcome.Imported(list.channels.size, list.groups.size, skippedLines, list.skippedVod)
            } else {
                ImportOutcome.NotModified
            }
        }
    }

    private suspend fun importXtream(
        playlist: PlaylistEntity,
        account: XtreamAccount,
        onProgress: suspend (ImportProgress) -> Unit,
    ): ImportOutcome {
        val user = fetchJson(account.apiUrl(), playlist) { XtreamJson.readUserInfo(it) }
        if (!user.authenticated) throw ImportException("The provider rejected the username or password")
        if (user.status != null && !user.status.equals("Active", ignoreCase = true)) {
            throw ImportException("The provider reports this account as ${user.status}")
        }
        // MPEG-TS has no playlist to poll, so it uses less data than HLS for the same stream.
        val extension = account.preferredFormat?.takeIf { it in user.formats || user.formats.isEmpty() }
            ?: if ("ts" in user.formats || user.formats.isEmpty()) "ts" else "m3u8"

        val allCategories = fetchJson(account.apiUrl("get_live_categories"), playlist) { XtreamJson.readCategories(it) }
        val (infoCategories, categories) = allCategories.partition { isProviderAccountInfo(it.name) }
        val infoCategoryIds = infoCategories.map { it.id }.toSet()
        val categoryNames = categories.associate { it.id to it.name }
        val categoryOrder = categories.withIndex().associate { (index, category) -> category.id to index }

        val list = ChannelCollector(playlist.id, groupOrder = categoryOrder)
        fetchJson(account.apiUrl("get_live_streams"), playlist) { reader ->
            XtreamJson.readLiveStreams(reader) { stream ->
                if (stream.type != null && stream.type != "live") return@readLiveStreams
                if (stream.categoryId in infoCategoryIds || isProviderAccountInfo(stream.name)) {
                    list.skipInfo()
                } else {
                    val entry = M3uEntry(
                        name = stream.name.ifEmpty { "Channel ${stream.streamId}" },
                        url = account.liveStreamUrl(stream.streamId, extension),
                        tvgChno = stream.number,
                        tvgId = stream.epgChannelId,
                        tvgLogo = stream.icon,
                        groupTitle = stream.categoryId?.let { categoryNames[it] },
                    )
                    list.add(entry, groupKey = stream.categoryId?.takeIf { it in categoryNames })
                }
                if (list.atProgressStep) onProgress(ImportProgress(bytesRead = 0, totalBytes = -1, list.channels.size))
            }
        }
        if (list.channels.isEmpty()) throw ImportException("The provider returned no live channels")
        val changed = save(playlist, list) { copy(etag = null, lastModified = null, accountExpiresAt = user.expiresAt) }
        return if (changed) ImportOutcome.Imported(list.channels.size, list.groups.size, skippedLines = 0) else ImportOutcome.NotModified
    }

    private suspend fun <T> fetchJson(url: HttpUrl, playlist: PlaylistEntity, read: suspend (JsonReader) -> T): T {
        val request = Request.Builder().url(url).apply { playlist.userAgent?.let { header("User-Agent", it) } }.build()
        return execute(request).use { response ->
            if (!response.isSuccessful) throw ImportException("Server answered HTTP ${response.code}")
            try {
                JsonReader(response.body.charStream()).use { read(it) }
            } catch (e: IllegalStateException) {
                throw ImportException("The provider sent a response that isn't Xtream JSON", e)
            } catch (e: IOException) {
                throw ImportException("Download failed: ${e.message}", e)
            }
        }
    }

    /**
     * Network calls retry on connection errors and 5xx, so an import started before Wi-Fi is up,
     * or during a provider hiccup, doesn't fail. 4xx answers are final.
     */
    private suspend fun execute(request: Request): Response {
        var lastError: IOException? = null
        for (attempt in 0 until RETRY_DELAYS_MS.size + 1) {
            if (attempt > 0) delay(RETRY_DELAYS_MS[attempt - 1])
            currentCoroutineContext().ensureActive()
            try {
                val response = client.newCall(request).execute()
                if (response.code !in 500..599 || attempt == RETRY_DELAYS_MS.size) return response
                response.close()
            } catch (e: IOException) {
                lastError = e
            }
        }
        throw ImportException("Couldn't reach the server: ${lastError?.message ?: "server error"}", lastError)
    }

    /**
     * Saves [list] in place of the playlist's channels and groups, in one transaction, unless it is
     * the same as the saved one; either way the playlist gets [update] and a new sync time.
     * Returns whether the channels changed.
     */
    private suspend fun save(playlist: PlaylistEntity, list: ChannelCollector, update: PlaylistEntity.() -> PlaylistEntity): Boolean =
        db.withTransaction {
            val changed = !isSameList(list, groupDao.all(playlist.id), channelDao.all(playlist.id))
            if (changed) {
                playlistDao.replaceChannels(playlist.id, list.groups, list.channels)
                db.libraryDao().relinkAfterImport(playlist.id)
                db.userListDao().relinkAfterImport(playlist.id)
            }
            playlistDao.update(playlist.update().copy(lastSync = System.currentTimeMillis()))
            changed
        }

    /** Whether [list] holds the same channels, in the same groups and order, as [savedChannels]. */
    private fun isSameList(list: ChannelCollector, savedGroups: List<GroupEntity>, savedChannels: List<ChannelEntity>): Boolean {
        if (savedChannels.size != list.channels.size || savedGroups.size != list.groups.size) return false
        val savedGroupsById = savedGroups.associateBy { it.id }
        return savedChannels.zip(list.channels).all { (saved, new) ->
            val savedGroup = saved.groupId?.let { savedGroupsById[it] }
            val newGroup = new.groupIndex?.let { list.groups[it] }
            saved.copy(id = 0, groupId = null) == new.channel &&
                savedGroup?.title == newGroup?.title && savedGroup?.sortOrder == newGroup?.sortOrder
        }
    }

    /** Collects channels in memory and creates groups on first sight. */
    private inner class ChannelCollector(
        private val playlistId: Long,
        /** Preferred group order by key (Xtream category order); unknown keys go after, in order seen. */
        private val groupOrder: Map<String, Int>,
    ) {
        private val groupIndexes = HashMap<String, Int>()
        val groups = ArrayList<GroupEntity>()
        val channels = ArrayList<NewChannel>()
        var skippedVod = 0
            private set

        /** True right after an [add] that completed another [PROGRESS_STEP] channels; callers report progress then. */
        var atProgressStep = false
            private set

        fun skipVod() {
            skippedVod++
            atProgressStep = false
        }

        fun skipInfo() {
            atProgressStep = false
        }

        suspend fun add(entry: M3uEntry, groupKey: String?) {
            val groupIndex = groupKey?.let { key ->
                groupIndexes.getOrPut(key) {
                    groups += GroupEntity(playlistId = playlistId, title = entry.groupTitle ?: key, sortOrder = groupOrder[key] ?: (groupOrder.size + groups.size))
                    groups.lastIndex
                }
            }
            channels += NewChannel(groupIndex, entry.toChannel(playlistId, sortOrder = channels.size))
            atProgressStep = channels.size % PROGRESS_STEP == 0
            if (atProgressStep) currentCoroutineContext().ensureActive()
        }
    }

    private fun M3uEntry.toChannel(playlistId: Long, sortOrder: Int) = ChannelEntity(
        playlistId = playlistId,
        groupId = null,
        name = name,
        number = tvgChno,
        streamUrl = url,
        logoUrl = tvgLogo,
        tvgId = tvgId,
        tvgName = tvgName,
        catchupType = catchup,
        catchupSource = catchupSource,
        catchupDays = catchupDays,
        tvgShift = tvgShift,
        userAgent = userAgent,
        referrer = referrer,
        sortOrder = sortOrder,
    )

    /** Xtream URLs put VOD under /movie/ and /series/; live streams use /live/ or no prefix. */
    private fun M3uEntry.isXtreamVod(): Boolean = "/movie/" in url || "/series/" in url

    private fun BufferedSource.isGzip(): Boolean = request(2) && rangeEquals(0, GZIP_MAGIC)

    private class CountingSource(delegate: Source) : ForwardingSource(delegate) {
        var bytesRead = 0L
            private set

        override fun read(sink: Buffer, byteCount: Long): Long =
            super.read(sink, byteCount).also { if (it > 0) bytesRead += it }
    }

    private companion object {
        const val PROGRESS_STEP = 1_000

        // Parsing a big list takes seconds of CPU on a slow TV: the player and the screen go first.
        val IMPORT_DISPATCHER = Executors.newSingleThreadExecutor { task ->
            Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                task.run()
            }, "playlist-import")
        }.asCoroutineDispatcher()
        val RETRY_DELAYS_MS = longArrayOf(2_000, 5_000)
        val GZIP_MAGIC = "1f8b".decodeHex()
    }
}
