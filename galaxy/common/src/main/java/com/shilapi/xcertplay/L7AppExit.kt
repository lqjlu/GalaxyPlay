package com.shilapi.xcertplay

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.network.CarPlayVpnService

/** 用户明确退出后先撤掉界面，再关闭会话并结束进程；清理超时仍执行退出。 */
internal object L7AppExit {
    private const val TAG = "L7AppExit"
    /** 退出时窗口已经撤走，会话清理只保留一个短兜底，避免进程长期滞留挡住再次打开。 */
    private const val EXIT_CLEANUP_TIMEOUT_MILLIS = 3_000L
    @Volatile var exiting = false
        private set
    private var finishing = false
    private var markAt = 0L
    private val handler = Handler(Looper.getMainLooper())

    /** 退出耗时按段记录，便于确认哪一步拖慢了窗口消失。 */
    private fun mark(name: String) {
        if (markAt == 0L) markAt = SystemClock.elapsedRealtime()
        Log.i(TAG, "$name +${SystemClock.elapsedRealtime() - markAt}ms")
    }

    fun confirm(context: Context): AlertDialog? {
        if (exiting) return null
        val ui = if (context is Activity) context else L7UiDensity.wrap(AppLocale.wrap(context))
        val dialog = L7Dialogs.builder(ui).setTitle(R.string.l7_exit_title)
            .setMessage(R.string.l7_exit_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.l7_exit_app) { _, _ -> exit(ui) }.create()
        if (context !is Activity) dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        dialog.show()
        return dialog
    }

    fun exit(context: Context) {
        if (exiting) return
        val app = context.applicationContext
        exiting = true
        markAt = SystemClock.elapsedRealtime()
        mark("exit")
        // 会话优雅关闭要等 controller.close/awaitClosed 与媒体中心注销（实测 1-2 秒），
        // 不能让它挡住退出的视觉反馈：先把任务切走让窗口立刻消失，清理完成后由 finish 结束进程。
        hide(context)
        mark("hidden")
        beginStop(app, EXIT_CLEANUP_TIMEOUT_MILLIS) {
            mark("session-stopped")
            finish(app)
        }
    }

    /** 系统统一清理应用数据并结束进程，避免遗漏未知旧配置或被内存缓存写回。 */
    fun reset(context: Context, onRejected: () -> Unit,
              clearData: () -> Boolean = { context.getSystemService(ActivityManager::class.java).clearApplicationUserData() }) {
        if (exiting) return
        exiting = true
        beginStop(context) {
            stopServices(context)
            if (!runCatching(clearData).getOrDefault(false)) {
                exiting = false
                onRejected()
            }
        }
    }

    /**
     * 优先把任务切到后台：窗口立刻消失，Activity 仍存活，随后的会话清理继续在有效界面上执行。
     * 只有拿不到 Activity 时才退回移除任务。
     */
    private fun hide(context: Context) {
        val activity = context as? Activity
        if (activity != null && runCatching { activity.moveTaskToBack(true) }.getOrDefault(false)) return
        dismissTasks(context.applicationContext)
    }

    /** 立即移除本应用任务，窗口随之消失；之后的会话清理不再影响用户看到的结果。 */
    private fun dismissTasks(context: Context) {
        context.getSystemService(ActivityManager::class.java)
            ?.appTasks.orEmpty().forEach { runCatching { it.finishAndRemoveTask() } }
    }

    private fun beginStop(context: Context, timeoutMillis: Long = 6_000L, completion: () -> Unit) {
        VehicleSteeringInputLog.close()
        L7ReportingTests.stop("APP_EXIT")
        L7WiredDiagnostics.stopped(context)
        L7StartupGuard.stopped()
        RemoteLogUpload.cancel()
        L7ProbeRunner.stop()
        L7DesktopNavigation.stop(context)
        L7DebugOverlayService.stop(context)
        GalaxyPerformanceService.stop(context)
        mark("pre-stop")
        var completed = false
        val fallback = Runnable {
            if (!completed) { completed = true; completion() }
        }
        // 兜底只保留有限时间：进程长时间滞留会让用户再次点开时看到“打不开”。
        handler.postDelayed(fallback, timeoutMillis)
        CarPlayBackgroundSession.stop {
            mark("stop-callback")
            handler.post { handler.removeCallbacks(fallback); fallback.run() }
        }
        mark("stop-requested")
    }

    private fun finish(context: Context) {
        if (finishing) return
        finishing = true
        mark("finish")
        stopServices(context)
        mark("services-stopped")
        dismissTasks(context)
        val manager = context.getSystemService(ActivityManager::class.java)
        // 留一个主线程周期完成窗口与服务销毁；仅允许结束本应用 UID/包名所属进程。
        handler.postDelayed({
            manager.runningAppProcesses.orEmpty().filter {
                it.uid == Process.myUid() && it.pid != Process.myPid() &&
                    (it.processName == context.packageName || it.processName.startsWith("${context.packageName}:"))
            }.forEach { Process.killProcess(it.pid) }
            mark("kill")
            Process.killProcess(Process.myPid())
        }, 150)
    }

    private fun stopServices(context: Context) {
        context.stopService(Intent(context, DiPlaySessionService::class.java))
        context.stopService(Intent(context, CarPlayVpnService::class.java))
        L7DebugOverlayService.stop(context)
        GalaxyPerformanceService.stop(context)
    }
}
