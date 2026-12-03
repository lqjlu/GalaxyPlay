package com.shilapi.xcertplay.network

import org.junit.Assert.*
import org.junit.Test

class L7WifiDirectPolicyTest {
    @Test fun onlyL7UsesFixedChannelWithinItsSelectedRegion() {
        // 两个地区策略都只保留 149-165，L7 固定 149；其余车型交给自动选频。
        for (model in listOf("l7", "l6", "custom", "unknown")) {
            assertEquals(if (model == "l7") 149 else null,
                L7WifiDirectPolicy.fixedChannel(model, GalaxyP2pRegion.MAINLAND_CHINA))
            assertEquals(if (model == "l7") 149 else null,
                L7WifiDirectPolicy.fixedChannel(model, GalaxyP2pRegion.OTHER_CONSERVATIVE))
        }
    }
}
