package com.shilapi.xcertplay.network

/**
 * 地区由用户明确选择；中文语言或车型标识不证明实际使用地点。
 *
 * 候选频道仅保留 5 GHz 高频段 149-165：2.4 GHz 与 P2P 共用单射频时干扰大、易卡顿，
 * 低频 5 GHz（36-48）也不在车载 P2P 稳定出画面的集合内。两个地区策略一致，
 * 后续若需放开须在实车确认射频许可与稳定性后再调整。
 */
enum class GalaxyP2pRegion(val policy: P2pChannelPolicy) {
    MAINLAND_CHINA(P2pChannelPolicy(listOf(149, 153, 157, 161, 165))),
    OTHER_CONSERVATIVE(P2pChannelPolicy(listOf(149, 153, 157, 161, 165)));

    companion object {
        fun fromStored(value: String?): GalaxyP2pRegion = if (value == null) MAINLAND_CHINA
            else entries.firstOrNull { it.name == value } ?: OTHER_CONSERVATIVE
    }
}
