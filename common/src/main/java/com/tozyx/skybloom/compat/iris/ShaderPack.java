package com.tozyx.skybloom.compat.iris;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;

/** Optional Iris public API. Recheck state so toggling a pack never needs a restart. */
public final class ShaderPack {
    private ShaderPack() {}
    private static Object api;
    private static Method enabled, shadow;
    static {
        try {
            Class<?> type = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            enabled = type.getMethod("isShaderPackInUse");
            shadow = type.getMethod("isRenderingShadowPass");
            api = type.getMethod("getInstance").invoke(null);
        } catch (ClassNotFoundException absent) {
            // Vanilla renderer
        } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger().warn("Iris API unavailable", e);
        }
    }

    private static final Method packName = lookupPackName();

    private static Method lookupPackName() {
        if (api == null) return null;
        try {
            return Class.forName("net.irisshaders.iris.Iris").getMethod("getCurrentPackName");
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    public static boolean photon() {
        if (packName == null) return false;
        try {
            String name = String.valueOf(packName.invoke(null)).toLowerCase(java.util.Locale.ROOT);
            return name.equals("photon_v1.4.zip") || name.equals("photon_v1.4");
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return false;
        }
    }

    public static boolean enabled() { return query(enabled); }
    public static boolean shadow() { return query(shadow); }

    private static boolean query(Method method) {
        if (api == null) return false;
        try {
            return Boolean.TRUE.equals(method.invoke(api));
        } catch (ReflectiveOperationException | LinkageError e) {
            api = null;
            LogUtils.getLogger().warn("Disabling Iris integration", e);
            return false;
        }
    }
}
