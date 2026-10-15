package moe.ouom.neriplayer.core.api.netease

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
 * File: moe.ouom.neriplayer.core.api.netease/NeteaseScrobbleReporter
 */

import com.github.luben.zstd.Zstd
import moe.ouom.neriplayer.core.logging.NPLogger
import moe.ouom.neriplayer.util.io.readBytesLimited
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.SecureRandom
import java.util.UUID

/**
 * 网易云听歌上报 (scrobble) 客户端。
 *
 * 依照 Android TV / 桌面客户端的上报方式实现：把歌曲播放记录构造成 PLV / PLD 日志，
 * 用 NCBL v3 容器格式加密（ChaCha20 流加密 + RSA 密钥包装 + Zstandard 压缩帧），
 * 再以 multipart/form-data 上传到 `clientlog3.music.163.com/api/clientlog/encrypt/upload`。
 *
 * 上报成功后才会计入用户的网易云听歌排行，参考：
 * - https://github.com/folltoshe/netease-report-listen-song
 * - https://github.com/cwuom/YPM_WinUI3 后端 ncbl.py
 */
object NeteaseScrobbleReporter {

    private const val UPLOAD_URL =
        "https://clientlog3.music.163.com/api/clientlog/encrypt/upload?multiupload=true"

    private const val FIELD_SEP = "\u0001"

    // ── ChaCha20 (与 ncbl.js / ncbl.py 完全一致: 96-bit nonce, 32-bit counter) ──
    private val SIGMA = intArrayOf(
        0x61707865.toInt(), 0x3320646E.toInt(), 0x79622D32.toInt(), 0x6B206574.toInt()
    )
    private val MASK32 = 0xFFFFFFFFL

    private fun rotl(x: Int, n: Int): Int = ((x shl n) or (x ushr (32 - n)))

    private fun quarterRound(s: IntArray, a: Int, b: Int, c: Int, d: Int) {
        s[a] = (s[a] + s[b])
        s[d] = s[d] xor s[a]
        s[d] = rotl(s[d], 16)
        s[c] = (s[c] + s[d])
        s[b] = s[b] xor s[c]
        s[b] = rotl(s[b], 12)
        s[a] = (s[a] + s[b])
        s[d] = s[d] xor s[a]
        s[d] = rotl(s[d], 8)
        s[c] = (s[c] + s[d])
        s[b] = s[b] xor s[c]
        s[b] = rotl(s[b], 7)
    }

    private fun chachaBlock(key: ByteArray, counter: Int, nonce: ByteArray): ByteArray {
        val state = IntArray(16)
        for (i in 0 until 4) state[i] = SIGMA[i]
        for (i in 0 until 8) {
            state[4 + i] = leInt(key, i * 4)
        }
        state[12] = counter
        state[13] = leInt(nonce, 0)
        state[14] = leInt(nonce, 4)
        state[15] = leInt(nonce, 8)

        val work = state.copyOf()
        repeat(10) {
            quarterRound(work, 0, 4, 8, 12)
            quarterRound(work, 1, 5, 9, 13)
            quarterRound(work, 2, 6, 10, 14)
            quarterRound(work, 3, 7, 11, 15)
            quarterRound(work, 0, 5, 10, 15)
            quarterRound(work, 1, 6, 11, 12)
            quarterRound(work, 2, 7, 8, 13)
            quarterRound(work, 3, 4, 9, 14)
        }

        val out = ByteArray(64)
        for (i in 0 until 16) {
            val value = (work[i] + state[i])
            out[i * 4] = (value and 0xFF).toByte()
            out[i * 4 + 1] = ((value ushr 8) and 0xFF).toByte()
            out[i * 4 + 2] = ((value ushr 16) and 0xFF).toByte()
            out[i * 4 + 3] = ((value ushr 24) and 0xFF).toByte()
        }
        return out
    }

    private fun chacha20(key: ByteArray, counter: Int, nonce: ByteArray, data: ByteArray): ByteArray {
        val out = ByteArray(data.size)
        var off = 0
        while (off < data.size) {
            val blockCounter = counter + (off ushr 6)
            val ks = chachaBlock(key, blockCounter, nonce)
            val end = minOf(off + 64, data.size)
            for (i in off until end) {
                out[i] = (data[i].toInt() xor ks[i - off].toInt()).toByte()
            }
            off += 64
        }
        return out
    }

    private fun leInt(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    // ── RSA-256 密钥包装 (NetEase NCBL; 256-bit 模数可分解, 用恢复出的私钥计算 e=65537 加密) ──
    private val RSA_N = java.math.BigInteger(
        "FD90BD466FF9BC8A3FEC2FBCF263B90D5C564879FA5D7AAB89B31C1D5CB4139D", 16
    )
    private val RSA_E = java.math.BigInteger("65537")

    private fun rsaWrap(keyA: ByteArray): ByteArray {
        val n = java.math.BigInteger(1, keyA)
        val wrapped = n.modPow(RSA_E, RSA_N)
        val bytes = wrapped.toByteArray()
        val result = ByteArray(32)
        if (bytes.size > 32) {
            System.arraycopy(bytes, bytes.size - 32, result, 0, 32)
        } else {
            System.arraycopy(bytes, 0, result, 32 - bytes.size, bytes.size)
        }
        return result
    }

    // ── NCBL v3 容器 ──
    private val MAGIC = byteArrayOf('N'.code.toByte(), 'C'.code.toByte(), 'B'.code.toByte(), 'L'.code.toByte())
    private const val NCBL_VERSION = 3
    private const val HEADER_FIXED_LEN = 70
    private const val META_BLOCK_TYPE = 0x4343
    private const val DEFAULT_MAX_FRAME = 0x8000

    private fun zstdCompress(data: ByteArray): ByteArray {
        return Zstd.compress(data)
    }

    internal fun encryptNcbl(meta: String, body: String, random: SecureRandom = SecureRandom()): ByteArray {
        val metaBuf = meta.toByteArray(Charsets.UTF_8)
        val bodyBuf = body.toByteArray(Charsets.UTF_8)

        val keyA = ByteArray(32).also { random.nextBytes(it) }
        if ((keyA[0].toInt() and 0xFF) >= 0xA3) {
            keyA[0] = 0xA2.toByte()
        }

        val keyB = rsaWrap(keyA)

        val uuid = ByteArray(16).also { random.nextBytes(it) }
        uuid[6] = ((uuid[6].toInt() and 0x0F) or 0x40).toByte()
        uuid[8] = ((uuid[8].toInt() and 0x3F) or 0x80).toByte()

        val nonce = uuid.copyOfRange(0, 12)
        val counter = leInt(uuid, 12) ushr 2
        val baseSeq = (random.nextInt() and 0xFFFF)

        val metaCipher = chacha20(keyB, counter, nonce, metaBuf)
        val metaBlock = ByteArray(4 + metaCipher.size)
        writeLeShort(metaBlock, 0, META_BLOCK_TYPE)
        writeLeShort(metaBlock, 2, metaCipher.size)
        System.arraycopy(metaCipher, 0, metaBlock, 4, metaCipher.size)
        val headerLen = HEADER_FIXED_LEN + metaBlock.size

        // NCBL v3 记录数据是一段 Zstandard 流, 压缩后再切帧加密
        val compressed = zstdCompress(bodyBuf)

        val frames = ArrayList<ByteArray>()
        var seq = baseSeq
        var off = 0
        while (true) {
            val chunk = compressed.copyOfRange(off, minOf(off + DEFAULT_MAX_FRAME, compressed.size))
            val cipher = chacha20(keyA, counter, nonce, chunk)
            val head = ByteArray(6)
            writeLeShort(head, 0, cipher.size)
            writeLeInt(head, 2, seq)
            frames += head
            frames += cipher
            seq += 1
            off += DEFAULT_MAX_FRAME
            if (off >= compressed.size) break
        }
        val trailing = frames.reduce { acc, bytes -> acc + bytes }
        val frameCount = seq - baseSeq

        val header = ByteArray(HEADER_FIXED_LEN)
        System.arraycopy(MAGIC, 0, header, 0, 4)
        writeLeInt(header, 4, NCBL_VERSION)
        writeLeShort(header, 8, headerLen)
        System.arraycopy(uuid, 0, header, 10, 16)
        System.arraycopy(keyB, 0, header, 26, 32)
        writeLeInt(header, 58, baseSeq)
        writeLeInt(header, 62, baseSeq + frameCount - 1)
        writeLeInt(header, 66, trailing.size)

        return header + metaBlock + trailing
    }

    private fun writeLeShort(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun writeLeInt(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        bytes[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    // ── PLV / PLD 记录构建 (桌面客户端格式) ──
    internal data class ScrobbleContext(
        val cookies: Map<String, String>
    )

    internal data class ScrobbleSong(
        val id: Long,
        val bitrate: Int,
        val level: String,
        val time: Long
    )

    internal data class ScrobbleSource(
        val id: String,
        val name: String
    )

    internal fun buildPlv(
        ctx: ScrobbleContext,
        song: ScrobbleSong,
        source: ScrobbleSource,
        now: Long = System.currentTimeMillis()
    ): JSONObject {
        val app = appInfo(ctx.cookies)
        val addRefer = "[F:63][$now#933#${app["version"]}#${app["versionCode"]}#c9156c3]" +
            "[e][2][23][cell_pc_songlist_song:2|page_pc_songlist_songflow|page_mine_like_music]" +
            "[${song.id}:song:x:x|:::|${source.id}:list::]"
        val multiRefers = listOf(
            "[F:26][s][18][_ai]",
            "[F:26][s][12][_ai]",
            "[F:63][$now#933#${app["version"]}#${app["versionCode"]}#c9156c3]" +
                "[e][2][8][cell_pc_main_tab_entrance:6|page_pc_main_tab][我喜欢的音乐:spm::|:::]",
            "[F:26][s][5][_ai]",
            "[F:26][s][0][_ai]"
        )
        return JSONObject().apply {
            put("mode", "circulation")
            put("download", 0)
            put("alg", "")
            put("status", "front")
            put("id", song.id.toString())
            put("bitrate", song.bitrate)
            put("type", "song")
            put("is_listentogether", 0)
            put("source", source.name)
            put("is_heart", 0)
            put("resource_ratio", "")
            put("resource_time", song.time)
            put("musiceffect_id", "")
            put("app_mode", 2)
            put("bitrate_level", song.level)
            put("_addrefer", addRefer)
            put("_multirefers", JSONArray(multiRefers))
            put("vipType", ctx.cookies["vipType"] ?: "")
            put("fee", 1)
            put("file", 4)
            put("rightSource", 0)
            put("sourceId", source.id)
            put("sourcetype", "track")
            put("libra_abt", "")
            put("channel", app["channel"])
            put("curStartChannel", "")
        }
    }

    internal fun buildPld(
        ctx: ScrobbleContext,
        song: ScrobbleSong,
        source: ScrobbleSource,
        played: Int,
        now: Long = System.currentTimeMillis()
    ): JSONObject {
        val app = appInfo(ctx.cookies)
        val addRefer = "[F:63][$now#616#${app["version"]}#${app["versionCode"]}#c9156c3]" +
            "[e][2][92][btn_pc_cover_play|cell_pc_songlist_song:6|page_pc_songlist_songflow|page_mine_like_music]" +
            "[:::|${song.id}:song:x:x|:::|${source.id}:list::]"
        val multiRefers = listOf(
            "[F:26][s][87][_ai]",
            "[F:26][s][81][_ai]",
            "[F:26][s][75][_ai]",
            "[F:26][s][69][_ai]",
            "[F:26][s][63][_ai]"
        )
        return JSONObject().apply {
            put("mode", "circulation")
            put("download", 0)
            put("alg", "")
            put("status", "front")
            put("id", song.id.toString())
            put("time", played)
            put("type", "song")
            put("is_listentogether", 0)
            put("source", source.name)
            put("is_heart", 0)
            put("realtime", played)
            put("resource_ratio", "")
            put("resource_time", song.time)
            put("musiceffect_id", "1001")
            put("app_mode", 1)
            put("lyriceffect", "default")
            put("displayMode", "classic")
            put("bitrate", song.bitrate)
            put("bitrate_level", song.level)
            put("_addrefer", addRefer)
            put("_multirefers", JSONArray(multiRefers))
            put("vipType", ctx.cookies["vipType"] ?: "")
            put("fee", 8)
            put("file", 4)
            put("rightSource", 0)
            put("sourceId", source.id)
            put("sourcetype", "track")
            put("end", "interrupt")
            put("libra_abt", "")
            put("channel", app["channel"])
            put("curStartChannel", "")
        }
    }

    // ── Cookie → 设备/鉴权上下文 ──
    private fun appInfo(cookies: Map<String, String>): Map<String, String> {
        val cid = cookies["WNMCID"] ?: cookies["wnmcid"] ?: generateWnmcIdCompat()
        return mapOf(
            "version" to (cookies["appver"] ?: "3.1.35"),
            "versionCode" to (cookies["versioncode"] ?: "205293"),
            "channel" to (cookies["channel"] ?: "netease")
        ).plus("cid" to cid)
    }

    private fun generateWnmcIdCompat(): String {
        val letters = CharArray(6) {
            ('a'.code + java.security.SecureRandom().nextInt(26)).toChar()
        }
        return "${letters.joinToString("")}.${System.currentTimeMillis()}.01.0"
    }

    private fun buildMetaJson(ctx: ScrobbleContext): String {
        val app = appInfo(ctx.cookies)
        val cookies = ctx.cookies
        return JSONObject().apply {
            put("JSESSIONID-WYYY", cookies["JSESSIONID-WYYY"] ?: "")
            put("MUSIC_U", cookies["MUSIC_U"] ?: "")
            put("NMTID", cookies["NMTID"] ?: "")
            put("WEVNSM", cookies["WEVNSM"] ?: "1.0.0")
            put("WNMCID", app["cid"])
            put("__csrf", cookies["__csrf"] ?: "")
            put("_iuqxldmzr_", "33")
            put("_ntes_nnid", cookies["_ntes_nnid"] ?: ",")
            put("_ntes_nuid", cookies["_ntes_nuid"] ?: "")
            put("appver", "${app["version"]}.${app["versionCode"]}")
            put("channel", app["channel"])
            put("clientSign", cookies["clientSign"] ?: "")
            put("deviceId", cookies["deviceId"] ?: cookies["sDeviceId"] ?: "")
            put("mode", cookies["mode"] ?: cookies["mobilename"] ?: "")
            put("ntes_kaola_ad", "1")
            put("os", cookies["os"] ?: "pc")
            put("osver", cookies["osver"] ?: DEFAULT_OSVER)
        }.toString()
    }

    private const val DEFAULT_OSVER = "Microsoft-Windows-11-Professional-build-26220-64bit"
    private const val DEFAULT_APP_VERSION = "3.1.35"

    private fun buildCookieStr(ctx: ScrobbleContext): String {
        val cookies = ctx.cookies
        val app = appInfo(cookies)
        val sessionId = cookies["JSESSIONID-WYYY"] ?: ""
        val musicU = cookies["MUSIC_U"] ?: ""
        val nmtid = cookies["NMTID"] ?: ""
        val wevnsm = cookies["WEVNSM"] ?: "1.0.0"
        val wnmcid = app["cid"].orEmpty()
        val csrf = cookies["__csrf"] ?: ""
        val nnid = cookies["_ntes_nnid"] ?: ","
        val nuid = cookies["_ntes_nuid"] ?: ""
        val clientSign = cookies["clientSign"] ?: ""
        val deviceId = cookies["deviceId"] ?: cookies["sDeviceId"] ?: ""
        val model = cookies["mode"] ?: cookies["mobilename"] ?: ""
        val os = cookies["os"] ?: "pc"
        val osver = cookies["osver"] ?: DEFAULT_OSVER
        val appver = "${app["version"]}.${app["versionCode"]}"
        val channel = app["channel"].orEmpty()
        return listOf(
            "JSESSIONID-WYYY=$sessionId",
            "MUSIC_U=$musicU",
            "NMTID=$nmtid",
            "WEVNSM=$wevnsm",
            "WNMCID=$wnmcid",
            "__csrf=$csrf",
            "__remember_me=true",
            "_iuqxldmzr_=33",
            "_ntes_nnid=$nnid",
            "_ntes_nuid=$nuid",
            "appver=$appver",
            "channel=$channel",
            "clientSign=$clientSign",
            "deviceId=$deviceId",
            "mode=$model",
            "ntes_kaola_ad=1",
            "os=$os",
            "osver=$osver"
        ).joinToString("; ")
    }

    private fun buildRecords(records: List<Pair<String, JSONObject>>, now: Long): String {
        return records.joinToString(separator = "") { (action, data) ->
            "$now${FIELD_SEP}$action${FIELD_SEP}${data.toString()}"
        }
    }

    private fun buildFileName(random: SecureRandom, seq: Int): String {
        val a = 10000 + random.nextInt(90000)
        val rand = 1 + (random.nextInt().toLong() and 0xFFFFFFFFL)
        return "op_${a}_${seq}_$rand"
    }

    /**
     * 上报一首歌的 PLV + PLD 记录。
     *
     * @param cookies 当前网易云 Cookie（必须包含 MUSIC_U）
     * @param songId 网易云歌曲 ID
     * @param bitrate 码率 (kbps)
     * @param level 音质级别 (standard/higher/exhigh/lossless/...)
     * @param totalTimeMs 歌曲完整时长 (毫秒)
     * @param playedMs 实际播放时长 (毫秒)
     * @param sourceId 来源 ID (一般是播放列表 ID 或歌曲 ID)
     * @param sourceName 来源名称
     * @param client 可选的 OkHttpClient
     * @return 是否上报成功
     */
    fun report(
        cookies: Map<String, String>,
        songId: Long,
        bitrate: Int = 320,
        level: String = "exhigh",
        totalTimeMs: Long,
        playedMs: Long,
        sourceId: String = songId.toString(),
        sourceName: String = "list",
        client: OkHttpClient? = null,
        http1Client: OkHttpClient? = null,
        plvOnly: Boolean = false,
        pldOnly: Boolean = false
    ): Boolean {
        val musicU = cookies["MUSIC_U"]?.takeIf { it.isNotBlank() } ?: return false
        if (musicU.isBlank()) return false

        val ctx = ScrobbleContext(cookies)
        // 桌面客户端协议中 resource_time / time / realtime 的单位都是秒
        val totalSec = totalTimeMs.coerceAtLeast(0L) / 1000L
        val playedSec = minOf(playedMs.coerceAtLeast(0L), totalTimeMs.coerceAtLeast(0L)) / 1000L
        val song = ScrobbleSong(
            id = songId,
            bitrate = bitrate.coerceAtLeast(1),
            level = level,
            time = totalSec
        )
        val source = ScrobbleSource(id = sourceId, name = sourceName)

        val now = System.currentTimeMillis()
        val nowSec = now / 1000L
        val played = playedSec.toInt()
        val appVersion = appInfo(cookies)["version"] ?: DEFAULT_APP_VERSION

        val metaJson = buildMetaJson(ctx)
        val cookieStr = buildCookieStr(ctx)

        try {
            var plvOk = true
            if (!pldOnly) {
                val plvBody = buildRecords(
                    listOf("_plv" to buildPlv(ctx, song, source, now)),
                    nowSec
                )
                val plvPayload = encryptNcbl(metaJson, plvBody)
                plvOk = uploadPayload(
                    payload = plvPayload,
                    cookieStr = cookieStr,
                    appVersion = appVersion,
                    random = SecureRandom(),
                    seq = 0,
                    client = client,
                    http1Client = http1Client
                )
            }
            if (!plvOk) {
                NPLogger.w(
                    "NERI-NeteaseScrobble",
                    "PLV 上报失败: songId=$songId"
                )
                return false
            }
            if (plvOnly) return true

            var pldOk = true
            if (!plvOnly) {
                val pldBody = buildRecords(
                    listOf("_pld" to buildPld(ctx, song, source, played, now)),
                    nowSec
                )
                val pldPayload = encryptNcbl(metaJson, pldBody)
                pldOk = uploadPayload(
                    payload = pldPayload,
                    cookieStr = cookieStr,
                    appVersion = appVersion,
                    random = SecureRandom(),
                    seq = 1,
                    client = client,
                    http1Client = http1Client
                )
            }
            if (!pldOk) {
                NPLogger.w(
                    "NERI-NeteaseScrobble",
                    "PLV 成功但 PLD 失败: songId=$songId"
                )
                return false
            }

            NPLogger.d(
                "NERI-NeteaseScrobble",
                "PLV/PLD 文件接收成功（未验证云端入库）: songId=$songId, playedMs=$playedMs, totalMs=$totalTimeMs"
            )
            return true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            NPLogger.w(
                "NERI-NeteaseScrobble",
                "上报异常: songId=$songId, error=${e.message}"
            )
            return false
        }
    }

    private fun uploadPayload(
        payload: ByteArray,
        cookieStr: String,
        appVersion: String,
        random: SecureRandom,
        seq: Int,
        client: OkHttpClient?,
        http1Client: OkHttpClient?
    ): Boolean {
        val boundary = UUID.randomUUID().toString().replace("-", "")
        val fileName = buildFileName(random, seq)

        val body = MultipartBody.Builder(boundary)
            .setType("multipart/form-data".toMediaType())
            .addFormDataPart("file", fileName, payload.toRequestBody("multipart/form-data".toMediaType()))
            .build()

        val request = Request.Builder()
            .url(UPLOAD_URL)
            .header("Content-Type", "multipart/form-data; boundary=$boundary")
            .header("Referer", "https://music.163.com/di")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Safari/537.36 Chrome/91.0.4472.164 NeteaseMusicDesktop/$appVersion"
            )
            // 注意：不要手动设置 Accept-Encoding，否则 OkHttp 不再透明解压 gzip 响应
            .header("Accept-Language", "zh-CN,zh;q=0.8")
            .header("Cookie", cookieStr)
            .post(body)
            .build()

        val okClient = client ?: OkHttpClient()
        val executeClient = if (http1Client != null) http1Client else okClient
        executeClient.newCall(request).execute().use { resp ->
            val raw = runCatching {
                resp.body?.byteStream()?.use { it.readBytesLimited(4L * 1024L * 1024L) }
            }.getOrNull() ?: run {
                NPLogger.w(
                    "NERI-NeteaseScrobble",
                    "上传响应体读取失败: code=${resp.code}, headerEncoding=${resp.header("Content-Encoding")}"
                )
                return false
            }
            val text = String(raw, Charsets.UTF_8)
            val root = runCatching { JSONObject(text) }.getOrNull() ?: run {
                NPLogger.w(
                    "NERI-NeteaseScrobble",
                    "上传响应解析失败: code=${resp.code}, encoding=${resp.header("Content-Encoding")}, len=${raw.size}, head=" +
                        text.take(200)
                )
                return false
            }
            val code = root.optInt("code", -1)
            val successFiles = root.optJSONObject("data")?.optJSONArray("successfiles")
            val matched = successFiles != null && (0 until successFiles.length()).any {
                successFiles.optString(it) == fileName
            }
            if (code != 200 || !matched) {
                NPLogger.w(
                    "NERI-NeteaseScrobble",
                    "上传未命中 successfiles: code=$code, resp=$text"
                )
                return false
            }
            return true
        }
    }
}
