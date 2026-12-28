package com.tozyx.skybloom;

import com.mojang.logging.LogUtils;

public final class SkyBloom {
    public static final String ID = "skybloom";

    private SkyBloom() {}

    public static void init() {
        LogUtils.getLogger().info("SkyBloomFireWorks initialized");
    }
}
