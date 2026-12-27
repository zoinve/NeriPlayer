package moe.ouom.neriplayer.ui.screen.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.ouom.neriplayer.core.di.AppContainer
import moe.ouom.neriplayer.data.identity.stableKey
import moe.ouom.neriplayer.data.model.SongItem

internal enum class HistorySource { LOCAL, RECENT, WEEK, ALL }

internal data class CloudHistory(
    val snapshot: RecentSongsSnapshot = RecentSongsSnapshot.Empty,
    val loading: Boolean = false,
    val failed: Boolean = false
)

internal fun parseCloudHistory(source: HistorySource, raw: String): RecentSongsSnapshot {
    fun row(index: Int, song: SongItem, count: Int? = null) =
        RecentSongRowItem(song, song.stableKey(), "$source:$index:${song.id}", count)
    val rows = when (source) {
        HistorySource.RECENT -> parseNeteaseRecentPlaySongs(raw).mapIndexed { i, entry -> row(i, entry.song) }
        HistorySource.WEEK -> parseNeteaseUserRecordWeek(raw).mapIndexed { i, entry -> row(i, entry.song, entry.playCount) }
        HistorySource.ALL -> parseNeteaseUserRecordAll(raw).mapIndexed { i, entry -> row(i, entry.song, entry.playCount) }
        HistorySource.LOCAL -> error("Local history uses the play history repository")
    }
    return RecentSongsSnapshot(rows, rows.map { it.song })
}

@Composable
internal fun rememberCloudHistory(source: HistorySource, account: String?, refresh: Int): CloudHistory {
    if (source == HistorySource.LOCAL || account.isNullOrBlank()) return CloudHistory()
    val client = AppContainer.neteaseClient
    val revision by client.historyUpdates.collectAsStateWithLifecycle()
    return key(account, source) {
        val state by produceState(CloudHistory(loading = true), revision, refresh) {
            value = value.copy(loading = true, failed = false)
            value = try {
                withContext(Dispatchers.IO) {
                    val weekly = if (source == HistorySource.RECENT) null else source == HistorySource.WEEK
                    CloudHistory(parseCloudHistory(source, client.getPlayHistory(weekly)))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                value.copy(loading = false, failed = true)
            }
        }
        state
    }
}
