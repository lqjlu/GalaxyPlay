package com.shilapi.xcertplay.network

/**
 * 地区由用户明确选择；中文语言或车型标识不证明实际使用地点。
 *
 * 候选保留全部常用 5 GHz（36/40/44/48/149/153/157/161/165），移除 2.4 GHz：
 * 单射频芯片下 P2P 与 STA(wlan0) 同频才稳定，而车机常见路由器落在 36/149，
 * 若只留 149-165 会让 wlan0 在 36 时被迫跨信道、产生卡顿。2.4 GHz 干扰大且
 * 与蓝牙共存差，仍不提供。
 */
enum class GalaxyP2pRegion(val policy: P2pChannelPolicy) {
    MAINLAND_CHINA(P2pChannelPolicy(listOf(36, 40, 44, 48, 149, 153, 157, 161, 165))),
    OTHER_CONSERVATIVE(P2pChannelPolicy(listOf(36, 40, 44, 48, 149, 153, 157, 161, 165)));

    companion object {
        fun fromStored(value: String?): GalaxyP2pRegion = if (value == null) MAINLAND_CHINA
            else entries.firstOrNull { it.name == value } ?: OTHER_CONSERVATIVE
    }
}
