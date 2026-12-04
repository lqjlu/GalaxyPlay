package com.shilapi.xcertplay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean

/** 安装、更新或开机后补写小窗来源目录；不依赖用户打开应用或播放音乐。 */
class GalaxyMediaSourceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val relevant = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> true
            Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REPLACED ->
                intent.data?.schemeSpecificPart == app.packageName
            else -> false
        }
        if (!relevant) return
        // 广播返回后进程即成空壳，必须持有待处理结果，等目录写入完成或超时再结束。
        val pending = goAsync()
        val finished = AtomicBoolean()
        val handler = Handler(Looper.getMainLooper())
        val finish = {
            if (finished.compareAndSet(false, true)) {
                handler.removeCallbacksAndMessages(null)
                runCatching { pending.finish() }
            }
        }
        handler.postDelayed(finish, TIMEOUT_MILLIS)
        GalaxyOemSourceBootstrap.start(app) { finish() }
    }

    private companion object {
        /** 留出余量，避免超过后台广播的处理上限。 */
        const val TIMEOUT_MILLIS = 6_000L
    }
}
