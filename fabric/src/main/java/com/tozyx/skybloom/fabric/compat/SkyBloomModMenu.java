package com.tozyx.skybloom.fabric.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import com.tozyx.skybloom.client.config.PerformanceScreen;

public final class SkyBloomModMenu implements ModMenuApi {
    @Override public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return PerformanceScreen::create;
    }
}
