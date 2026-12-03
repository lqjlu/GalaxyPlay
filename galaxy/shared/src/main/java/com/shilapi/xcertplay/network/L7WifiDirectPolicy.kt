package com.shilapi.xcertplay.network

/** L7 已出画面的信道策略；IP 地址模式由用户的车型配置决定。 */
object L7WifiDirectPolicy {
    // L7 默认对齐 36：实测该频段最干净，且与车机常见 STA 频道同频时单射频不跨信道，
    // 音频 rebuffers 明显低于 149/157/165。仍受用户所选地区约束，不越过地区许可。
    fun fixedChannel(model: String, region: GalaxyP2pRegion): Int? =
        36.takeIf { model == "l7" && region.policy.allows(it) }
}
