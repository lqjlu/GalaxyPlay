package com.shilapi.xcertplay

import android.content.Context
import android.os.Build
import com.shilapi.xcertplay.network.GalaxyP2pAutoJoin
import com.shilapi.xcertplay.network.GalaxyWlanStaSuspend
import com.shilapi.xcertplay.network.WirelessHotspotInfo
import com.shilapi.xcertplay.orchestration.CarPlayRuntimeConfig
import com.shilapi.xcertplay.orchestration.CarPlayTransport
import com.shilapi.xcertplay.orchestration.WirelessHotspotMode

/** Wi-Fi Direct 共用自动加入准备；只捕获连接快照，不依赖车型与配置模板。 */
internal object GalaxyP2pPreparation {
    fun beforeGroup(config: CarPlayRuntimeConfig, api: Int = Build.VERSION.SDK_INT):
        ((Int?, () -> Boolean, (String) -> Unit) -> Unit)? {
        if (forSession(config, api) == null) return null
        return { frequency, cancelled, log -> GalaxyP2pAutoJoin.prepareBeforeGroup(frequency, cancelled, log) }
    }

    fun forSession(config: CarPlayRuntimeConfig,
                   api: Int = Build.VERSION.SDK_INT): ((WirelessHotspotInfo, () -> Boolean, (String) -> Unit) -> Unit)? {
        if (api != 30 || config.transport != CarPlayTransport.WIRELESS ||
            config.wirelessHotspotMode != WirelessHotspotMode.WIFI_P2P) return null
        return { info, cancelled, log -> GalaxyP2pAutoJoin.prepare(info, cancelled, log) }
    }

    /**
     * 带 Context 的重载：进入 Wi-Fi Direct 前先停用 STA 连接。
     *
     * AOSP Android 11 在 STA 已连接时把周期扫描间隔设为 0，实测每 2~3 秒扫一次；单射频车型
     * 在扫描期间离开 P2P 信道，音频视频成段丢失。断开 STA 后扫描降到 10 秒级。停用失败不影响
     * 建组流程，P2P 组解散或下次启动自动恢复。
     */
    fun forSession(config: CarPlayRuntimeConfig, context: Context,
                   api: Int = Build.VERSION.SDK_INT): ((WirelessHotspotInfo, () -> Boolean, (String) -> Unit) -> Unit)? {
        val base = forSession(config, api) ?: return null
        val app = context.applicationContext
        return { info, cancelled, log ->
            runCatching { GalaxyWlanStaSuspend.suspend(app, log) }
            base(info, cancelled, log)
        }
    }
}
