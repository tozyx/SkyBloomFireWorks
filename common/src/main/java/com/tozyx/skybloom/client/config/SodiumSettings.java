package com.tozyx.skybloom.client.config;

import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.client.render.Preview;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPointForge;
import net.caffeinemc.mods.sodium.api.config.StorageEventHandler;
import net.caffeinemc.mods.sodium.api.config.structure.*;
import net.caffeinemc.mods.sodium.client.config.ConfigManager;
import net.caffeinemc.mods.sodium.client.config.structure.BooleanOption;
import net.caffeinemc.mods.sodium.client.config.structure.IntegerOption;
import net.caffeinemc.mods.sodium.client.config.structure.OptionPage;
import net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen;
import net.minecraft.client.Minecraft;
import net.caffeinemc.mods.sodium.api.config.option.OptionImpact;
import net.caffeinemc.mods.sodium.client.config.structure.EnumOption;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.*;

import static com.tozyx.skybloom.client.config.PerformanceConfig.*;

/** Optional Sodium 0.8 integration. The loader only instantiates this when Sodium asks for it. */
@ConfigEntryPointForge(SkyBloom.ID)
public final class SodiumSettings implements ConfigEntryPoint, StorageEventHandler {
    private final PerformanceConfig defaults = new PerformanceConfig();
    private PerformanceConfig pending;

    private static ResourceLocation id(String key) {
        return ResourceLocation.fromNamespaceAndPath(SkyBloom.ID, key);
    }

    private static Component label(String key) {
        return Component.translatable("gui.skybloom.settings." + key);
    }

    private PerformanceConfig draft() {
        if (pending == null) pending = Preview.settings().copy();
        return pending;
    }

    private IntegerOptionBuilder slider(ConfigBuilder builder, String key, int[] values,
            ToIntFunction<PerformanceConfig> get, ObjIntConsumer<PerformanceConfig> set,
            IntFunction<Component> format) {
        return builder.createIntegerOption(id(key))
            .setName(label(key.equals("shells") ? "shells_label" : key))
            .setTooltip(label(key + "_hint"))
            .setImpact(OptionImpact.valueOf(SettingImpact.forKey(key).name()))
            .setRange(0, values.length - 1, 1)
            .setDefaultValue(Arrays.binarySearch(values, get.applyAsInt(defaults)))
            .setValueFormatter(i -> format.apply(values[i]))
            .setBinding(i -> set.accept(draft(), values[i]),
                () -> Arrays.binarySearch(values, get.applyAsInt(Preview.settings())))
            .setStorageHandler(this);
    }

    private BooleanOptionBuilder toggle(ConfigBuilder builder, String key, Predicate<PerformanceConfig> get,
            BiConsumer<PerformanceConfig, Boolean> set) {
        return builder.createBooleanOption(id(key)).setName(label(key)).setTooltip(label(key + "_hint"))
            .setImpact(OptionImpact.valueOf(SettingImpact.forKey(key).name()))
            .setDefaultValue(get.test(defaults))
            .setBinding(v -> set.accept(draft(), v), () -> get.test(Preview.settings()))
            .setStorageHandler(this);
    }

    @Override public void registerConfigLate(ConfigBuilder b) {
        var limits = b.createOptionGroup().setName(label("limits"));
        limits.addOption(b.createEnumOption(id("preset"), Quality.class)
            .setName(label("preset")).setTooltip(label("preset_hint"))
            .setImpact(OptionImpact.valueOf(SettingImpact.forKey("preset").name()))
            .setElementNameProvider(v -> Component.translatable("gui.skybloom." + NAMES[v.ordinal()]))
            .setDefaultValue(Quality.HIGH)
            // The preset is derived from the seven controls, never saved separately.
            .setBinding(v -> {}, () -> Quality.values()[Preview.settings().preset()])
            .setStorageHandler(this));
        limits.addOption(slider(b, "shells", SHELLS, c -> c.maxShells, (c,v) -> c.maxShells=v,
            v -> Component.literal(Integer.toString(v))));
        limits.addOption(slider(b, "budget", BUDGETS, c -> c.instances, (c,v) -> c.instances=v,
            v -> Component.literal(String.format(Locale.ROOT, "%,d", v))));
        limits.addOption(toggle(b, "adaptive", c -> c.adaptive, (c,v) -> c.adaptive=v));
        limits.addOption(slider(b, "target", TARGETS, c -> c.target, (c,v) -> c.target=v,
            PerformanceScreen::targetLabel)
            .setEnabledProvider(state -> state.readBooleanOption(id("adaptive")), id("adaptive")));
        limits.addOption(slider(b, "warmup", new int[]{0,1,2,3}, c -> c.warmup.ordinal(),
            (c,v) -> c.warmup=Warmup.values()[v],
            v -> Component.translatable("gui.skybloom." + Warmup.values()[v].label)));

        var details = b.createOptionGroup().setName(label("details"));
        IntFunction<Component> percent = v -> Component.literal(v + "%");
        details.addOption(slider(b, "embers", DENSITY, c -> c.embers, (c,v) -> c.embers=v, percent));
        details.addOption(slider(b, "smoke", DENSITY, c -> c.smoke, (c,v) -> c.smoke=v, percent));
        details.addOption(slider(b, "trails", new int[]{1,2,3}, c -> c.trailStep, (c,v) -> c.trailStep=v,
            v -> label(v==1 ? "full" : v==2 ? "two" : "three")));
        details.addOption(slider(b, "reflection", new int[]{0,1,2}, c -> c.reflection, (c,v) -> c.reflection=v,
            v -> label(v==0 ? "off" : v==1 ? "half" : "full")));
        details.addOption(toggle(b, "flash", c -> c.flash, (c,v) -> c.flash=v));
        details.addOption(toggle(b, "debug", PerformanceConfig::diagnostics, (c,v) -> c.debug=v)
            .setDefaultValue(false));
        details.addOption(b.createExternalButtonOption(id("reset"))
            .setName(label("defaults")).setTooltip(label("reset_hint"))
            .setScreenConsumer(parent -> Minecraft.getInstance().setScreen(new ConfirmScreen(confirmed -> {
                if (confirmed) resetPage();
                Minecraft.getInstance().setScreen(parent);
            }, label("defaults"), label("reset_hint"), label("defaults"), label("cancel")))));
        b.registerOwnModOptions().addPage(b.createOptionPage().setName(label("title"))
            .addOptionGroup(limits).addOptionGroup(details));
        PerformanceScreen.sodiumPage = SodiumSettings::openPage;
    }

    private static Screen openPage(Screen parent) {
        var config = ConfigManager.CONFIG;
        if (config == null) return null;
        for (var mod : config.getModOptions()) {
            if (!SkyBloom.ID.equals(mod.configId())) continue;
            for (var page : mod.pages()) {
                if (page instanceof OptionPage options) return VideoSettingsScreen.createScreen(parent, options);
            }
        }
        return null;
    }

    @Override public void afterSave() {
        var changes = pending;
        pending = null;
        if (changes == null) return;
        var mc = Minecraft.getInstance();
        if (!Preview.settings().diagnostics() && changes.diagnostics()) {
            // Let Sodium finish Apply/Done before presenting the confirmation.
            mc.tell(() -> {
                Screen parent = mc.screen;
                mc.setScreen(new ConfirmScreen(confirmed -> {
                    changes.debug = confirmed;
                    mc.setScreen(parent);
                    save(changes);
                    if (!confirmed) ConfigManager.CONFIG.resetAllOptionsFromBindings();
                }, label("warning"), label("debug_apply"), label("confirm"), label("cancel")));
            });
        } else save(changes);
    }

    private static void save(PerformanceConfig changes) {
        try {
            Preview.applySettings(changes);
        } catch (IOException | RuntimeException ex) {
            LogUtils.getLogger().warn("Cannot save SkyBloom settings", ex);
            Minecraft.getInstance().tell(() -> {
                var mc = Minecraft.getInstance();
                Screen parent = mc.screen;
                ConfigManager.CONFIG.resetAllOptionsFromBindings();
                mc.setScreen(new AlertScreen(() -> mc.setScreen(parent), label("title"), label("error")));
            });
        }
    }

    private enum Quality { LOW, MEDIUM, HIGH, ULTRA, CUSTOM }
    private boolean syncing;

    private void resetPage() {
        syncing = true;
        try {
            for (String key : new String[]{"preset","shells","budget","adaptive","target","warmup",
                    "embers","smoke","trails","reflection","flash","debug"}) {
                ConfigManager.CONFIG.getOption(id(key)).resetToDefault();
            }
        } finally {
            syncing = false;
        }
    }

    // Sodium bindings run only on Apply. Mirror edits in the pending controls immediately.
    @SuppressWarnings("unchecked")
    public void optionChanged(Object value) {
        var config = ConfigManager.CONFIG;
        if (syncing || config == null) return;
        syncing = true;
        try {
            var preset = (EnumOption<Quality>)config.getOption(id("preset"));
            if (preset == null) return;
            var c = new PerformanceConfig();
            c.maxShells = SHELLS[config.readIntOption(id("shells"), false)];
            c.instances = BUDGETS[config.readIntOption(id("budget"), false)];
            c.embers = DENSITY[config.readIntOption(id("embers"), false)];
            c.smoke = DENSITY[config.readIntOption(id("smoke"), false)];
            c.trailStep = config.readIntOption(id("trails"), false) + 1;
            c.reflection = config.readIntOption(id("reflection"), false);
            c.flash = config.readBooleanOption(id("flash"), false);
            if (!(value instanceof Quality choice)) {
                preset.modifyValue(Quality.values()[c.preset()]);
                return;
            }
            // Custom is a status, not a selectable preset. Wrap in either direction.
            Quality next = choice == Quality.CUSTOM
                ? (c.preset() == 0 ? Quality.ULTRA : Quality.LOW) : choice;
            preset.modifyValue(next);
            c.preset(next.ordinal());
            change("shells", Arrays.binarySearch(SHELLS, c.maxShells));
            change("budget", Arrays.binarySearch(BUDGETS, c.instances));
            change("embers", Arrays.binarySearch(DENSITY, c.embers));
            change("smoke", Arrays.binarySearch(DENSITY, c.smoke));
            change("trails", c.trailStep-1);
            change("reflection", c.reflection);
            ((BooleanOption)config.getOption(id("flash"))).modifyValue(c.flash);
        } finally {
            syncing = false;
        }
    }

    private static void change(String key, int index) {
        ((IntegerOption)ConfigManager.CONFIG.getOption(id(key))).modifyValue(index);
    }
}
