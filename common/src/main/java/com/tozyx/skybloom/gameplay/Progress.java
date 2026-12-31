package com.tozyx.skybloom.gameplay;

import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.crafting.FlameColor;
import com.tozyx.skybloom.engine.ShellDesign;
import com.tozyx.skybloom.item.ShellData;
import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/** One overworld SavedData file per participant, written only when dirty. */
public final class Progress extends SavedData {
    private static final Factory<Progress> FACTORY = new Factory<>(Progress::new,Progress::new,
        net.minecraft.util.datafix.DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private static final int DESIGN_LIMIT = 256;
    private static final FlameColor[] COLORS = FlameColor.values();
    private static final ShellDesign.Shape[] SHAPES = ShellDesign.Shape.values();
    private static final ShellDesign.Star[] STARS = ShellDesign.Star.values();
    private static final ShellDesign.Path[] PATHS = ShellDesign.Path.values();
    private final Set<Long> designs = new HashSet<>();
    private final long[] colors = new long[COLORS.length], shapes = new long[SHAPES.length],
        stars = new long[STARS.length], paths = new long[PATHS.length];
    private long crafted, batches, fired, redstone, boxes, adjustable, tilted, fullBoxes;
    private int best, height, layers, depth, grants;
    private final int[] window = new int[20];
    private long lastTick = -1;
    private int recent;
    // Only undelivered events are saved. Completed criteria belong to vanilla.
    private long pending, completed;
    private boolean syncQueued;

    private Progress() {}

    private Progress(CompoundTag tag, HolderLookup.Provider registries) {
        crafted=tag.getLong("Crafted");
        batches=tag.getLong("Batches");
        fired=tag.getLong("Fired");
        redstone=tag.getLong("Redstone");
        boxes=tag.getLong("BoxShots");
        fullBoxes=tag.getLong("FullBoxes");
        adjustable=tag.getLong("Adjustable");
        tilted=tag.getLong("Tilted");
        best=tag.getInt("Best");
        height=tag.getInt("Height");
        layers=tag.getInt("Layers");
        depth=tag.getInt("Depth");
        grants=tag.getInt("Grants");
        pending=tag.getLong("Pending");
        for (long id : tag.getLongArray("Designs")) designs.add(id);
        read(tag,"Colors",colors);
        read(tag,"Shapes",shapes);
        read(tag,"Stars",stars);
        read(tag,"Paths",paths);
    }

    private static void read(CompoundTag tag, String name, long[] dest) {
        var values = tag.getLongArray(name);
        System.arraycopy(values,0,dest,0,Math.min(values.length,dest.length));
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("Crafted",crafted);
        tag.putLong("Batches",batches);
        tag.putLong("Fired",fired);
        tag.putLong("Redstone",redstone);
        tag.putLong("BoxShots",boxes);
        tag.putLong("FullBoxes",fullBoxes);
        tag.putLong("Adjustable",adjustable);
        tag.putLong("Tilted",tilted);
        tag.putInt("Best",best);
        tag.putInt("Height",height);
        tag.putInt("Layers",layers);
        tag.putInt("Depth",depth);
        tag.putInt("Grants",grants);
        tag.putLong("Pending",pending);
        tag.putLongArray("Designs",designs.stream().mapToLong(Long::longValue).toArray());
        tag.putLongArray("Colors",colors.clone());
        tag.putLongArray("Shapes",shapes.clone());
        tag.putLongArray("Stars",stars.clone());
        tag.putLongArray("Paths",paths.clone());
        return tag;
    }

    private static Progress of(MinecraftServer server, UUID id) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY,"skybloom_"+id);
    }

    static Progress of(ServerPlayer player) { return of(player.server,player.getUUID()); }
    public static int unlocked(ServerPlayer player) {
        if (!GameplayConfig.get().research()) return Research.ALL;
        var data=of(player);
        return Research.earned(data.rank()) | data.grants;
    }

    static void change(ServerPlayer player, int mask, boolean grant) {
        var data = of(player);
        data.grants = grant ? data.grants | mask : data.grants & ~mask;
        data.setDirty();
        GameplayView.sync(player);
    }

    static int grants(ServerPlayer player) { return of(player).grants; }

    static int count(ServerPlayer player) { return eligibleCount(of(player).completed); }
    private int rank() { return GameplayConfig.get().rankRequirements.rank(eligibleCount(completed)); }

    static int eligibleCount(long completed) { return Long.bitCount(completed & ELIGIBLE); }

    // Rank nodes mirror progress for the vanilla UI. They never grant permissions themselves.
    private void milestones(ServerPlayer player) {
        int rank = (completed & (ELIGIBLE | Goal.ROOT.bit())) == 0 ? 0 : rank();
        for (int i=0;i<MILESTONES.length;i++) {
            var holder=player.server.getAdvancements().get(MILESTONES[i]);
            if (holder==null) continue;
            var tracker=player.getAdvancements();
            boolean done=tracker.getOrStartProgress(holder).isDone();
            if (i<rank && !done) tracker.award(holder,"done");
            if (i>=rank && done) tracker.revoke(holder,"done");
        }
    }

    public static void login(ServerPlayer player) {
        var data=of(player);
        data.restore(player,player.server.getAdvancements());
        if (GameplayConfig.get().enableStatistics) data.deliver(player);
        if (!data.syncQueued) {
            data.milestones(player);
            GameplayView.sync(player);
        }
    }

    private void restore(ServerPlayer player, net.minecraft.server.ServerAdvancementManager manager) {
        completed=0;
        for (var goal : GOALS) {
            var holder=manager.get(goal.key);
            if (holder!=null && player.getAdvancements().getOrStartProgress(holder).isDone())
                completed |= goal.bit();
        }
        if ((pending & completed)!=0) {
            pending &= ~completed;
            setDirty();
        }
    }

    public static void reload(ServerPlayer player, net.minecraft.server.ServerAdvancementManager manager) {
        var data=of(player);
        data.restore(player,manager);
        if (!data.syncQueued) {
            data.milestones(player);
            GameplayView.sync(player);
        }
    }

    public static void resetStatistics(ServerPlayer player) {
        var data=of(player);
        data.designs.clear();
        for (long[] counts : List.of(data.colors,data.shapes,data.stars,data.paths)) Arrays.fill(counts,0);
        data.crafted=data.batches=data.fired=data.redstone=data.boxes=data.adjustable=data.tilted=data.fullBoxes=0;
        data.best=data.height=data.layers=data.depth=0;
        data.clearWindow();
        data.pending=0;
        // Vanilla revokes completed criteria itself. Keep explicit operator grants.
        data.setDirty();
    }

    private void clearWindow() {
        Arrays.fill(window,0);
        lastTick=-1;
        recent=0;
    }

    public static void changed(ServerPlayer player, ResourceLocation key, boolean done) {
        var goal=BY_KEY.get(key);
        if (goal==null) return;
        var data=of(player);
        if (!done && (goal==Goal.SALVO || goal==Goal.FESTIVAL)) data.clearWindow();
        long bit=goal.bit();
        if ((data.pending & bit)!=0) {
            data.pending &= ~bit;
            data.setDirty();
        }
        if (((data.completed & bit)!=0)==done) return;
        data.completed=done ? data.completed | bit : data.completed & ~bit;
        if ((bit & (ELIGIBLE | Goal.ROOT.bit()))==0 || data.syncQueued) return;
        // Coalesce a volley or a bulk grant. The crafting check already sees the new mask.
        data.syncQueued=true;
        var server=player.server;
        var id=player.getUUID();
        server.tell(new net.minecraft.server.TickTask(server.getTickCount(),() -> {
            data.syncQueued=false;
            var online=server.getPlayerList().getPlayer(id);
            if (online==null) return;
            data.milestones(online);
            GameplayView.sync(online);
        }));
    }

    // Append only. Bit positions are persisted so offline launches can award progress on login.
    enum Goal {
        CRAFT, FIVE, TWENTY, LAUNCH, MANUAL, REDSTONE, TILTED, BOX, SALVO, FESTIVAL, THOUSAND,
        RED, GREEN, BLUE, YELLOW, PURPLE, FIVE_COLORS, ALL_COLORS, SHIFT, WILLOW, BEES, SPLIT, TWINKLE,
        TABLE, SALT, PALETTE, ROOT;
        final ResourceLocation key = ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,
            "progression/"+name().toLowerCase(Locale.ROOT));
        long bit() { return 1L << ordinal(); }
    }
    private static final Goal[] GOALS = Goal.values();

    private static final long ELIGIBLE = ((1L << GOALS.length)-1)
        & ~(Goal.ROOT.bit() | Goal.SALVO.bit() | Goal.FESTIVAL.bit() | Goal.THOUSAND.bit());
    private static final ResourceLocation[] MILESTONES = new ResourceLocation[4];
    static {
        for (int i=0;i<MILESTONES.length;i++)
            MILESTONES[i]=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"progression/rank_"+(i+1));
    }
    private static final Map<ResourceLocation,Goal> BY_KEY = new HashMap<>();
    static { for (var goal : GOALS) BY_KEY.put(goal.key,goal); }

    private void earn(Goal goal) { pending |= goal.bit() & ~completed; }

    private void deliver(ServerPlayer player) {
        long remaining=pending;
        while (remaining!=0) {
            var goal=GOALS[Long.numberOfTrailingZeros(remaining)];
            remaining &= ~goal.bit();
            var holder=player.server.getAdvancements().get(goal.key);
            if (holder!=null) player.getAdvancements().award(holder,"done");
        }
    }

    public static void crafted(ServerPlayer player, ShellDesign design, int count) {
        if (!GameplayConfig.get().enableStatistics) return;
        var data = of(player);
        data.crafted += count;
        data.batches++;
        data.earn(Goal.CRAFT);
        if (data.designs.size() < DESIGN_LIMIT) data.designs.add(new DesignProfile(design).signature());
        if (data.designs.size() >= 5) data.earn(Goal.FIVE);
        if (data.designs.size() >= 20) data.earn(Goal.TWENTY);
        data.setDirty();
        data.deliver(player);
    }

    public static void launch(MinecraftServer server, UUID owner, String json, boolean automatic,
                              boolean box, boolean adjustable, int tilt, boolean completedBox) {
        if (owner == null || !GameplayConfig.get().enableStatistics) return;
        var data = of(server,owner);
        long previous = data.pending;
        data.record(ShellData.profile(json),server.overworld().getGameTime(),automatic,box,adjustable,tilt,completedBox);
        data.setDirty();
        if (previous != data.pending) {
            var player = server.getPlayerList().getPlayer(owner);
            if (player != null) data.deliver(player);
        }
    }

    private void record(DesignProfile profile, long tick, boolean automatic, boolean box, boolean moving,
                        int tilt, boolean completedBox) {
        fired++;
        earn(Goal.LAUNCH);
        if (automatic) { redstone++; earn(Goal.REDSTONE); }
        else earn(Goal.MANUAL);
        if (box) boxes++;
        if (moving) adjustable++;
        if (tilt > 0) { tilted++; earn(Goal.TILTED); }
        if (completedBox) { fullBoxes++; earn(Goal.BOX); }
        if (fired >= 1000) earn(Goal.THOUSAND);
        height=Math.max(height,profile.height);
        layers=Math.max(layers,profile.layers);
        depth=Math.max(depth,profile.depth);
        paths[profile.path.ordinal()]++;
        for (var shape : profile.shapes) shapes[shape.ordinal()]++;
        for (var star : profile.stars) {
            stars[star.ordinal()]++;
            switch (star) {
                case willow -> earn(Goal.WILLOW);
                case twinkle -> earn(Goal.TWINKLE);
                case bees -> earn(Goal.BEES);
                case colorShift -> earn(Goal.SHIFT);
                default -> { }
            }
        }
        if (profile.depth > 0) earn(Goal.SPLIT);
        for (var color : profile.colors) {
            colors[color.ordinal()]++;
            switch (color) {
                case RED -> earn(Goal.RED);
                case GREEN -> earn(Goal.GREEN);
                case BLUE -> earn(Goal.BLUE);
                case YELLOW -> earn(Goal.YELLOW);
                case PURPLE -> earn(Goal.PURPLE);
                default -> { }
            }
        }
        if ((completed & (Goal.FIVE_COLORS.bit() | Goal.ALL_COLORS.bit())) !=
                (Goal.FIVE_COLORS.bit() | Goal.ALL_COLORS.bit())) {
            int total = 0;
            for (long n : colors) if (n > 0) total++;
            if (total >= 5) earn(Goal.FIVE_COLORS);
            if (total == colors.length) earn(Goal.ALL_COLORS);
        }
        if (lastTick < 0 || tick < lastTick || tick-lastTick >= window.length) {
            Arrays.fill(window,0);
            recent=0;
        } else for (long t=lastTick+1; t<=tick; t++) {
            int slot=(int)(t%window.length);
            recent-=window[slot];
            window[slot]=0;
        }
        lastTick=tick;
        window[(int)(tick%window.length)]++;
        best=Math.max(best,++recent);
        if (recent >= 16) earn(Goal.SALVO);
        if (recent >= 64) earn(Goal.FESTIVAL);
    }

    Component summary(String name) {
        return Component.translatable("stats.skybloom.summary",name,crafted,batches,
            designs.size()==DESIGN_LIMIT ? DESIGN_LIMIT+"+" : Integer.toString(designs.size()),
            fired,fired-redstone,redstone,fired-boxes-adjustable,adjustable,boxes,fullBoxes,tilted,best,height,layers,depth)
            .append(details("colors",COLORS,colors)).append(details("shapes",SHAPES,shapes))
            .append(details("stars",STARS,stars)).append(details("paths",PATHS,paths));
    }

    private static Component details(String group, Enum<?>[] keys, long[] counts) {
        var line = Component.literal("\n").append(Component.translatable("stats.skybloom."+group));
        for (int i=0;i<keys.length;i++) if (counts[i]>0)
            line.append(" ").append(Component.translatable("stats.skybloom.value."+keys[i].name().toLowerCase(Locale.ROOT)))
                .append(" ×"+counts[i]);
        return line;
    }
}
