package moe.ouom.neriplayer.testing

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import moe.ouom.neriplayer.core.api.netease.NeteaseScrobbleReporter
import moe.ouom.neriplayer.core.di.AppContainer
import moe.ouom.neriplayer.data.platform.netease.parseNeteaseUserRecordAll
import moe.ouom.neriplayer.data.platform.netease.parseNeteaseUserRecordWeek

/**
 * 仅供 debug 构建使用：直接触发网易云听歌上报 / 查询听歌排行计数，
 * 用于验证服务端计数条件。通过 adb broadcast 调用。
 */
class ScrobbleDebugReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                when (intent.action) {
                    ACTION_SCROBBLE -> handleScrobble(intent)
                    ACTION_RECORD -> handleRecord(intent)
                    else -> log("unsupported action: ${intent.action}")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "debug action failed", t)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun handleScrobble(intent: Intent) {
        val client = AppContainer.neteaseClient
        if (!client.hasLogin()) {
            log("未登录网易云，无法上报")
            return
        }
        val cookies = runCatching { client.getCookies() }.getOrNull().orEmpty()
        val songId = intent.getLongExtra(EXTRA_SONG_ID, 0L)
        if (songId <= 0L) {
            log("songId 无效")
            return
        }
        val totalMs = intent.getLongExtra(EXTRA_TOTAL_MS, DEFAULT_TOTAL_MS)
        val playedMs = intent.getLongExtra(EXTRA_PLAYED_MS, totalMs)
        val delayPldSec = intent.getIntExtra(EXTRA_DELAY_PLD_SEC, 0)

        val started = System.currentTimeMillis()
        val plvOk = NeteaseScrobbleReporter.report(
            cookies = cookies,
            songId = songId,
            totalTimeMs = totalMs,
            playedMs = playedMs,
            plvOnly = true
        )
        log("PLV 阶段结果=$plvOk (${System.currentTimeMillis() - started}ms)")
        if (!plvOk) return

        val gapMs = delayPldSec * 1000L
        if (gapMs > 0L) {
            log("等待 ${delayPldSec}s 后再上报 PLD (模拟真实播放间隔)")
            Thread.sleep(gapMs)
        }
        val pldOk = NeteaseScrobbleReporter.report(
            cookies = cookies,
            songId = songId,
            totalTimeMs = totalMs,
            playedMs = playedMs,
            pldOnly = true
        )
        val total = System.currentTimeMillis() - started
        log("PLD 阶段结果=$pldOk, 总耗时=${total}ms")
    }

    private fun handleRecord(intent: Intent) {
        val client = AppContainer.neteaseClient
        if (!client.hasLogin()) {
            log("未登录网易云")
            return
        }
        val target = intent.getLongExtra(EXTRA_SONG_ID, 0L)
        val rawAll = client.getUserRecord(userId = 0L, type = 0)
        val all = parseNeteaseUserRecordAll(rawAll)
        log("allData 条数=${all.size}")
        val inAll = all.firstOrNull { it.song.id == target }
        log("songId=$target allData playCount=${inAll?.playCount ?: "不在榜"} score=${inAll?.score ?: "-"}")

        val rawWeek = client.getUserRecord(userId = 0L, type = 1)
        val week = parseNeteaseUserRecordWeek(rawWeek)
        val inWeek = week.firstOrNull { it.song.id == target }
        log("songId=$target weekData playCount=${inWeek?.playCount ?: "不在周榜"}")
    }

    private fun log(message: String) {
        Log.i(TAG, message)
    }

    companion object {
        private const val TAG = "NERI-ScrobbleDebug"

        const val ACTION_SCROBBLE = "moe.ouom.neriplayer.debug.SCROBBLE"
        const val ACTION_RECORD = "moe.ouom.neriplayer.debug.RECORD"

        const val EXTRA_SONG_ID = "song_id"
        const val EXTRA_TOTAL_MS = "total_ms"
        const val EXTRA_PLAYED_MS = "played_ms"
        const val EXTRA_DELAY_PLD_SEC = "delay_pld_sec"

        private const val DEFAULT_TOTAL_MS = 240_000L
    }
}
