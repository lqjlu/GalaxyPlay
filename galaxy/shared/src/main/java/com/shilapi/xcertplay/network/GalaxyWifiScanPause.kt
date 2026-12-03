package com.shilapi.xcertplay.network

import android.os.Build
import android.content.Context
import java.util.concurrent.TimeUnit

/** 与 P2P 广播配置共用已有本机维护通道；不启用服务或修改 ADB 设置。 */
object GalaxyWifiScanPause : WifiScanPauseControl {
    private val autojoin = ProcessWifiScanPause(fallback = { _, command -> GalaxyWifiScanShell.run(command) })

    override fun acquire(app: Context, owner: Any, current: () -> Boolean, log: (String) -> Unit) {
        // 连接流程每次都会走到这里（含会话复用），比会话激活回调更可靠。
        runCatching { GalaxyWlanStaSuspend.suspend(app, log) }
        autojoin.acquire(app, owner, current, log)
    }

    override fun recover(app: Context) { autojoin.recover(app) }

    override fun release(app: Context, owner: Any, log: (String) -> Unit) {
        autojoin.release(app, owner, log)
        runCatching { GalaxyWlanStaSuspend.restore(app, log) }
    }

    /*
     * IWifiScanner（CMD_DISABLE）路径在 Flyme Android 11 上会让 galaxy-scanner-control 助手
     * 在 Looper 退出时抛 getThread() 空指针并崩溃，且实测停扫不生效；核心 allowAutojoinGlobal
     * 已能可靠关闭 WifiConnectivityManager 的周期扫描。因此扫描停用的会话回调保持 no-op。
     *
     * 会话回调改用于停用 STA：AOSP 11 在 STA 已连接时把周期扫描间隔设为 0，单射频车型在
     * 扫描期间离开 P2P 信道，音视频成段丢失。此处不依赖建组流程，P2P 组复用时同样生效。
     */
    override fun sessionActive(app: Context, owner: Any, current: () -> Boolean, log: (String) -> Unit) {
        runCatching { GalaxyWlanStaSuspend.suspend(app, log) }
    }

    override fun sessionEnded(app: Context, owner: Any, log: (String) -> Unit) {
        runCatching { GalaxyWlanStaSuspend.restore(app, log) }
    }

    override fun scanObservation(owner: Any, updated: Boolean?) = Unit

    override fun diagnosticSnapshot(owner: Any): String = "ScanGuard stage=CORE_AUTOJOIN_ONLY"
}

internal object GalaxyWifiScanShell {
    fun run(command: String, api: Int = Build.VERSION.SDK_INT,
            connect: (Long) -> GalaxyP2pAutoJoin.Shell = { deadline ->
                GalaxyP2pLoopback.open(deadline, { false })
            }): WifiScanSwitchResult? {
        if (api != 30) return null
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WifiScanPause.HELPER_TIMEOUT_MS.toLong())
        // 连接失败尚未运行助手，可保留 ADB 的原始失败；发送后的异常必须保留待恢复标记。
        val shell = try { connect(deadline) } catch (_: Exception) { return null }
        return try {
            shell.use { WifiScanPause.parse(it.run(command)) }
        } catch (_: Exception) {
            WifiScanSwitchResult.UNKNOWN
        }
    }
}
