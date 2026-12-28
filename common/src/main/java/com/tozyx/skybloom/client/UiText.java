package com.tozyx.skybloom.client;

import net.minecraft.locale.Language;

/** Resolve labels at draw time so language and resource-pack reloads take effect. */
public final class UiText {
    private UiText() {}

    public static String tr(String key,Object... args) {
        return net.minecraft.network.chat.Component.translatable("gui.skybloom."+key,args).getString();
    }

    public static String tr(String key) {
        return Language.getInstance().getOrDefault("gui.skybloom."+key);
    }
}
