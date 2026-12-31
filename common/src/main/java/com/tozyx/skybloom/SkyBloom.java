package com.tozyx.skybloom;

import com.mojang.logging.LogUtils;

public final class SkyBloom {
    public static final String ID = "skybloom";
    public static final int OP_LEVEL = 2;

    public static final java.util.List<String> MATERIALS=java.util.List.of("shell_casing","fuse","copper_nugget");

    private SkyBloom() {}

    public static void init() {
        LogUtils.getLogger().info("SkyBloomFireWorks initialized");
    }
}
