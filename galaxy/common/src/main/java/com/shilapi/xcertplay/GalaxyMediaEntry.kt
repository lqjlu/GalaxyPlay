package com.shilapi.xcertplay

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** 原厂播放入口只返回当前会话；过期卡片不能自动连接或恢复已经停止的手机会话。 */
internal object GalaxyMediaEntry {
    const val PLAYER_ACTION = "com.galaxy.carplay.action.OPEN_CURRENT_PLAYER"

    /**
     * 卡片点击回设置首页；原厂小窗「放大」直接回投屏窗口。
     * 不再经设置页中转，避免小窗放大后先闪一下设置界面；无会话时由投屏窗口自行退回设置首页。
     */
    fun pendingIntent(context: Context, player: Boolean): PendingIntent = PendingIntent.getActivity(
        context, if (player) 43 else 42,
        (if (player) Intent(context, CarPlayHostActivity::class.java).setAction(PLAYER_ACTION)
        else Intent(context, GalaxySettingsActivity::class.java).putExtra("page", "home"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** 读取并清空小窗放大动作；同一 Intent 只生效一次，界面重建或重复 onResume 不再跳转。 */
    fun consume(intent: Intent?): Boolean {
        if (intent?.action != PLAYER_ACTION) return false
        intent.action = null
        return true
    }

    fun handle(intent: Intent, active: Boolean, stopping: Boolean, open: () -> Unit): Boolean {
        if (!consume(intent)) return false
        if (active && !stopping) open()
        return true
    }
}
