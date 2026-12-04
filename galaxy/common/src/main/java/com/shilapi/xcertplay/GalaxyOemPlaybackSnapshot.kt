package com.shilapi.xcertplay

import android.content.Context
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.media.CarPlayNowPlaying
import java.lang.reflect.InvocationHandler
import java.net.URLEncoder
import java.util.Locale

/** 原厂卡片读取完整播放信息；未取得手机数据或命令能力的字段明确保持不支持。 */
internal class GalaxyOemPlaybackSnapshot(
    context: Context,
    private val value: CarPlayNowPlaying,
    private val songTitle: String?,
    private val lyricContent: String?,
    private val source: Int,
    private val uuid: String,
    private val valid: () -> Boolean,
    private val artwork: () -> android.net.Uri?,
    private val controlEnabled: Boolean,
) : InvocationHandler {
    private val app = context.applicationContext
    private val appIcon = "android.resource://${app.packageName}/${app.applicationInfo.icon}"
    private val home = GalaxyMediaEntry.pendingIntent(app, player = false)
    private val player = GalaxyMediaEntry.pendingIntent(app, player = true)

    override fun invoke(proxy: Any?, method: java.lang.reflect.Method, args: Array<out Any?>?): Any? {
        if (!valid()) return when (method.returnType) {
            java.lang.Long.TYPE -> 0L
            java.lang.Integer.TYPE -> 0
            java.lang.Boolean.TYPE -> false
            else -> null
        }
        return when (method.name) {
            // 小窗把 getTitle 同时当标题和副标题；CarPlay 的 title 会随歌词滚动，标题位改用记忆的歌名。
            "getTitle" -> songTitle ?: value.title
            "getArtist" -> value.artist
            "getAlbum" -> value.album
            // 原厂歌词区只认 URL 编码的 LRC 文本，单句文本会被解析成零行并显示「暂无歌词」。
            "getLyricContent" -> lyricContent
            "getCurrentLyricSentence" -> value.title
            "getLyric" -> null
            "getDuration" -> value.durationMillis ?: 0L
            "getArtwork" -> artwork()
            "getSourceType" -> source
            "getPlaybackStatus" -> if (value.playing) 1 else 0
            "getPackageName" -> app.packageName
            "getAppName" -> app.getString(R.string.app_name)
            "getAppIcon" -> appIcon
            "getLaunchIntent" -> home
            "getPlayerIntent" -> player
            "getUuid" -> uuid
            // 服务以 getVip()!=0 标记会员限制；SDK 默认 -1 不能沿用到本应用。
            "getVip", "getDisplayId" -> 0
            "getPlayingMediaListType", "getPlayingItemPositionInQueue", "getRadioMode" -> -1
            "isSupportVrCtrlPlayStatus" -> controlEnabled
            else -> false
        }
    }

    companion object {
        /** 系统歌词解析器先 URLDecode，再按 [mm:ss.xx] 逐行解析；时间轴用当前进度定位这一句。 */
        internal fun lyricContent(line: String?, elapsedMillis: Long?): String? {
            val text = line?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val ms = (elapsedMillis ?: 0L).coerceAtLeast(0)
            val minutes = (ms / 60_000L).coerceIn(0, 99)
            val seconds = (ms / 1_000L) % 60L
            val hundredths = (ms % 1_000L) / 10L
            val lrc = String.format(Locale.US, "[%02d:%02d.%02d]%s\n", minutes, seconds, hundredths, text)
            return URLEncoder.encode(lrc, "UTF-8")
        }
    }
}
