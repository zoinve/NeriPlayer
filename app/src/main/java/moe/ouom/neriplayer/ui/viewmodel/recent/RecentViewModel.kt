package moe.ouom.neriplayer.ui.viewmodel.recent

/*
 * NeriPlayer - A unified Android player for streaming music and videos from multiple online platforms.
 * Copyright (C) 2025-2025 NeriPlayer developers
 * https://github.com/cwuom/NeriPlayer
 *
 * This software is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this software.
 * If not, see <https://www.gnu.org/licenses/>.
 *
 * File: moe.ouom.neriplayer.ui.viewmodel.recent/RecentViewModel
 */

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.ouom.neriplayer.core.di.AppContainer
import moe.ouom.neriplayer.core.api.netease.NeteaseRecentPlayReporter
import moe.ouom.neriplayer.core.logging.NPLogger
import moe.ouom.neriplayer.data.auth.common.SavedCookieAuthState
import moe.ouom.neriplayer.data.history.toSongItem
import moe.ouom.neriplayer.data.model.SongItem
import moe.ouom.neriplayer.data.platform.netease.NeteaseRecentPlayEntry
import moe.ouom.neriplayer.data.platform.netease.NeteaseUserRecordEntry
import moe.ouom.neriplayer.data.platform.netease.parseNeteaseRecentPlaySongs
import moe.ouom.neriplayer.data.platform.netease.parseNeteaseUserRecordAll
import moe.ouom.neriplayer.data.platform.netease.parseNeteaseUserRecordWeek

/** 听歌记录展示的数据源类型 */
enum class RecentDataSource {
    /** 未登录网易云，展示本地播放历史 */
    LOCAL_HISTORY,

    /** 已登录网易云，展示网易云服务端最近播放 */
    NETEASE_RECENT_PLAY,

    /** 已登录网易云，展示网易云听歌排行 */
    NETEASE_RANKING
}

/** 网易云听歌排行的时间范围 */
enum class NeteaseRankingPeriod {
    WEEK,
    ALL
}

data class RecentUiState(
    val dataSource: RecentDataSource = RecentDataSource.LOCAL_HISTORY,
    /** 本地历史模式下的歌曲列表 */
    val localSongs: List<SongItem> = emptyList(),
    val recentEntries: List<NeteaseRecentPlayEntry> = emptyList(),
    val rankingEntries: List<NeteaseUserRecordEntry> = emptyList(),
    val rankingPeriod: NeteaseRankingPeriod = NeteaseRankingPeriod.WEEK,
    val isLoading: Boolean = false,
    val error: String? = null
) {
    val isNeteaseSource: Boolean
        get() = dataSource != RecentDataSource.LOCAL_HISTORY

    val songs: List<SongItem>
        get() = when (dataSource) {
            RecentDataSource.LOCAL_HISTORY -> localSongs
            RecentDataSource.NETEASE_RECENT_PLAY -> recentEntries.map { it.song }
            RecentDataSource.NETEASE_RANKING -> rankingEntries.map { it.song }
        }

    /** 听歌排行模式下歌曲 id -> 播放次数 */
    val rankingPlayCounts: Map<Long, Int>
        get() = rankingEntries.associate { it.song.id to it.playCount }
}

class RecentViewModel(application: Application) : AndroidViewModel(application) {
    private val playHistoryRepo = AppContainer.playHistoryRepo
    private val neteaseCookieRepo = AppContainer.neteaseCookieRepo
    private val neteaseClient = AppContainer.neteaseClient

    private val _uiState = MutableStateFlow(
        RecentUiState(
            localSongs = playHistoryRepo.historyFlow.value.map { it.toSongItem() }
        )
    )
    val uiState: StateFlow<RecentUiState> = _uiState

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                neteaseCookieRepo.authHealthFlow,
                playHistoryRepo.historyFlow,
                NeteaseRecentPlayReporter.updates
            ) { health, history, _ ->
                Pair(health.state, history)
            }.collect { (authState, history) ->
                val loggedIn = authState != SavedCookieAuthState.Missing &&
                    neteaseClient.hasLogin()
                val songs = history.map { it.toSongItem() }
                if (!loggedIn) {
                    loadJob?.cancel()
                    _uiState.value = RecentUiState(
                        dataSource = RecentDataSource.LOCAL_HISTORY,
                        localSongs = songs
                    )
                    return@collect
                }

                // 登录后默认展示网易云最近播放；若当前已是排行模式则保持
                val current = _uiState.value
                val nextSource = when (current.dataSource) {
                    RecentDataSource.NETEASE_RECENT_PLAY, RecentDataSource.NETEASE_RANKING ->
                        current.dataSource
                    RecentDataSource.LOCAL_HISTORY -> RecentDataSource.NETEASE_RECENT_PLAY
                }
                _uiState.value = current.copy(
                    dataSource = nextSource,
                    localSongs = songs
                )
                refresh()
            }
        }
    }

    fun setDataSource(source: RecentDataSource) {
        val current = _uiState.value
        if (current.dataSource == source) return
        if (source == RecentDataSource.LOCAL_HISTORY && current.isNeteaseSource) {
            // 网易云数据源之间不允许手动切回本地（登录态变化时自动切换）
            return
        }
        _uiState.value = current.copy(dataSource = source, isLoading = true, error = null)
        refresh()
    }

    fun setRankingPeriod(period: NeteaseRankingPeriod) {
        val current = _uiState.value
        if (current.rankingPeriod == period) return
        _uiState.value = current.copy(rankingPeriod = period, isLoading = true, error = null)
        refresh()
    }

    private fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val source = _uiState.value.dataSource
            val period = _uiState.value.rankingPeriod
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    when (source) {
                        RecentDataSource.NETEASE_RECENT_PLAY ->
                            neteaseClient.getRecentPlaySongs(limit = 100)
                        RecentDataSource.NETEASE_RANKING ->
                            neteaseClient.getUserRecord(
                                type = if (period == NeteaseRankingPeriod.WEEK) 1 else 0
                            )
                        RecentDataSource.LOCAL_HISTORY -> null
                    }
                }.getOrElse { error ->
                    if (error is CancellationException) throw error
                    NPLogger.w("NERI-Recent", "网易云听歌数据拉取失败: ${error.message}")
                    null
                }
            }

            val state = _uiState.value
            if (state.dataSource != source) return@launch
            if (raw == null) {
                _uiState.value = state.copy(isLoading = false)
                return@launch
            }
            withContext(Dispatchers.Default) {
                when (source) {
                    RecentDataSource.NETEASE_RECENT_PLAY -> {
                        val entries = parseNeteaseRecentPlaySongs(raw)
                        val code = runCatching { org.json.JSONObject(raw).optInt("code", -1) }.getOrDefault(-1)
                        NPLogger.d("NERI-Recent", "云端最近播放读取: code=$code, count=${entries.size}")
                        _uiState.value = _uiState.value.copy(
                            recentEntries = entries,
                            isLoading = false,
                            error = null
                        )
                    }
                    RecentDataSource.NETEASE_RANKING -> {
                        val entries = if (state.rankingPeriod == NeteaseRankingPeriod.WEEK) {
                            parseNeteaseUserRecordWeek(raw)
                        } else {
                            parseNeteaseUserRecordAll(raw)
                        }
                        _uiState.value = _uiState.value.copy(
                            rankingEntries = entries,
                            isLoading = false,
                            error = null
                        )
                    }
                    RecentDataSource.LOCAL_HISTORY -> Unit
                }
            }
        }
    }
}
