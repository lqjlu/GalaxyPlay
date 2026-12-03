package com.shilapi.xcertplay.network

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build

/**
 * Wi-Fi Direct 会话期间临时停用车机 STA（wlan0）连接。
 *
 * AOSP Android 11 的 WifiConnectivityManager 在 STA 已连接时把周期扫描间隔设为 0——一次扫完
 * 立即再扫，实测每 2~3 秒一次、每次占用射频约 700ms。L7 是单射频 QCA6390，P2P 与 STA 共用
 * 同一 phy，扫描期间必须离开 P2P 信道，音频与视频包因此成段丢失（实测 rebuffers 连续增长、
 * 视频 dropped 92）。STA 不连任何网络时只剩 PNO，扫描回落到 10 秒一轮；实测 60 秒仅 2 次、
 * 重传 3.37%、音频零重缓冲。
 *
 * 因此 Wi-Fi Direct 建组前禁用当前已保存网络，P2P 组解散或应用下次启动时恢复。
 * 只改动已保存网络的自动连接状态，不关闭 Wi-Fi 射频，P2P 组本身不受影响。
 */
object GalaxyWlanStaSuspend {
    private const val PREFS = "galaxy_wlan_suspend"
    private const val KEY_NET_ID = "suspended_net_id"
    private const val NONE = -1

    @Volatile private var receiver: BroadcastReceiver? = null
    private val adb = com.shilapi.xcertplay.hud.BydAdbShell("GalaxyWlanSta")

    /** 禁用当前 STA 网络；已禁用或本来未连接时保持幂等。 */
    fun suspend(context: Context, log: (String) -> Unit) {
        val app = context.applicationContext
        val wifi = app.getSystemService(WifiManager::class.java)
        if (wifi == null) {
            log("WLAN_STA_SUSPEND skipped=NO_WIFI_SERVICE")
            return
        }
        val netId = runCatching { wifi.connectionInfo?.networkId ?: NONE }.getOrDefault(NONE)
        if (netId < 0) {
            log("WLAN_STA_SUSPEND skipped=STA_NOT_CONNECTED")
            watch(app, log)
            return
        }
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_NET_ID, NONE) == netId) {
            log("WLAN_STA_SUSPEND netId=$netId alreadyDisabled=true")
            watch(app, log)
            return
        }
        // 普通签名的 disableNetwork 会被系统拒绝（需要 NETWORK_SETTINGS），先走 shell 助手。
        val viaShell = switchViaShell(app, GalaxyWlanSuspendMain.DISABLE, netId)
        val disabled = viaShell || runCatching { wifi.disableNetwork(netId) }.getOrDefault(false)
        if (disabled) prefs.edit().putInt(KEY_NET_ID, netId).commit()
        log("WLAN_STA_SUSPEND netId=$netId disabled=$disabled viaShell=$viaShell")
        watch(app, log)
    }

    /** 恢复被本模块禁用的网络；会话结束、启动兜底和 P2P 断开都会走到这里。 */
    fun restore(context: Context, log: (String) -> Unit) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val netId = prefs.getInt(KEY_NET_ID, NONE)
        if (netId < 0) return
        val viaShell = switchViaShell(app, GalaxyWlanSuspendMain.ENABLE, netId)
        val wifi = app.getSystemService(WifiManager::class.java)
        val enabled = viaShell ||
            (wifi?.let { runCatching { it.enableNetwork(netId, true) }.getOrDefault(false) } ?: false)
        prefs.edit().remove(KEY_NET_ID).commit()
        log("WLAN_STA_RESTORE netId=$netId reconnected=$enabled viaShell=$viaShell")
        adb.close()
        unwatch(app)
    }

    /** 经已授权的本地 adb 以 shell 身份运行助手；失败返回 false 交给调用方降级。 */
    private fun switchViaShell(app: Context, action: String, netId: Int): Boolean {
        val apk = "'" + app.packageCodePath.replace("'", "'\"'\"'") + "'"
        val helper = GalaxyWlanSuspendMain::class.java.name
        val output = runCatching {
            adb.run(app, "CLASSPATH=$apk app_process /system/bin $helper $action $netId", 10_000)
        }.getOrNull() ?: return false
        val prefix = GalaxyWlanSuspendMain.HEADER + "|"
        return output.lineSequence().map(String::trim).lastOrNull { it.startsWith(prefix) } == prefix + "DONE"
    }

    /** 应用启动兜底：进程上次被杀时留下的禁用状态在此清除。 */
    fun recover(context: Context) = restore(context) { }

    private fun watch(app: Context, log: (String) -> Unit) {
        if (receiver != null) return
        val target = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action != WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION) return
                @Suppress("DEPRECATION")
                val info = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                if (info?.isConnected != true) restore(ctx.applicationContext, log)
            }
        }
        val filter = IntentFilter(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        val registered = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(target, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                app.registerReceiver(target, filter)
            }
        }
        if (registered.isSuccess) receiver = target
    }

    private fun unwatch(app: Context) {
        val target = receiver ?: return
        receiver = null
        runCatching { app.unregisterReceiver(target) }
    }
}
