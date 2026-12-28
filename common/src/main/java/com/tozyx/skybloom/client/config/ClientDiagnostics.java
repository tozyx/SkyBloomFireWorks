package com.tozyx.skybloom.client.config;

/** Set by the loader before the first world frame. Never persist a detected default. */
public final class ClientDiagnostics {
    private static volatile boolean development;

    private ClientDiagnostics() {}

    public static void initialize(boolean developmentEnvironment) {
        development = developmentEnvironment;
    }

    static boolean enabled(Boolean override) {
        return override == null ? development : override;
    }
}
