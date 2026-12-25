package com.re.music.data.track

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import com.re.music.data.Track

/**
 * 系统分享执行器：
 * - 本地曲目优先通过 MediaStore content:// uri 分享音频文件本体（只读临时授权，无需 FileProvider、不落副本）；
 *   若系统/目标分享组件拒绝音频流，自动降级为分享歌曲信息与链接。
 * - 在线曲目（未下载到本地）分享歌曲信息与官方歌曲链接。
 */
object TrackShareLauncher {

    fun share(context: Context, track: Track) {
        if (TrackShareModel.canShareAudioFile(track)) {
            val streamUri = track.uri.toUri()
            val audioIntent = Intent(Intent.ACTION_SEND).apply {
                type = TrackShareModel.audioMimeType(track)
                putExtra(Intent.EXTRA_STREAM, streamUri)
                putExtra(Intent.EXTRA_SUBJECT, track.title)
                putExtra(Intent.EXTRA_TEXT, TrackShareModel.buildShareText(track))
                // 部分接收方只认 ClipData 授权，一并带上确保跨应用可读
                clipData = ClipData.newRawUri("audio", streamUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (launchChooser(context, audioIntent)) return
            Toast.makeText(context, "未能分享音频文件，已改为发送歌曲信息", Toast.LENGTH_SHORT).show()
        }
        shareText(context, track)
    }

    fun shareText(context: Context, track: Track) {
        val textIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, track.title)
            putExtra(Intent.EXTRA_TEXT, TrackShareModel.buildShareText(track))
        }
        if (!launchChooser(context, textIntent)) {
            Toast.makeText(context, "未找到可用的分享应用", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchChooser(context: Context, send: Intent): Boolean = runCatching {
        val chooser = Intent.createChooser(send, "分享歌曲")
        if (context !is Activity) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }.isSuccess
}
