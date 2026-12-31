package com.tozyx.skybloom.launch;

import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.engine.LiftPath;
import com.tozyx.skybloom.engine.PresetData;
import com.tozyx.skybloom.engine.ShellDesign;
import com.tozyx.skybloom.item.BloomItem;
import com.tozyx.skybloom.item.ShellData;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Server thread only. Flight records hold no world, player or particle references. */
public final class ShellFlights {
    private static final Map<ServerLevel,List<ShellFlights>> ACTIVE=new WeakHashMap<>();
    private static final Map<String,ShellDesign.Launch> PRESETS=new HashMap<>();
    public interface Sender { void send(ServerLevel level,Vec3 pad,Impact impact); }
    public static Sender sender;

    // Each launch already carries a fresh server-generated 64-bit seed.
    public record Impact(long seed,Vec3 point,float time) implements CustomPacketPayload {
        public static final Type<Impact> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"impact"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Impact> CODEC=StreamCodec.of(
            (buf,e)->buf.writeLong(e.seed).writeDouble(e.point.x).writeDouble(e.point.y).writeDouble(e.point.z).writeFloat(e.time),
            buf->new Impact(buf.readLong(),new Vec3(buf.readDouble(),buf.readDouble(),buf.readDouble()),buf.readFloat()));
        @Override public Type<Impact> type() { return TYPE; }
    }

    public static void launch(ServerLevel level,BloomItem.Launch event,BlockPos launcher) {
        var lift=switch (event.preset()) {
            case "custom" -> ShellData.design(event.design()).launch();
            case "willow" -> ShellDesign.Launch.DEFAULT;
            default -> PRESETS.computeIfAbsent(event.preset(),id->{
                try { return PresetData.read(id).launch(); }
                catch (java.io.IOException | RuntimeException ex) {
                    com.mojang.logging.LogUtils.getLogger().warn("Missing flight profile {}",id,ex);
                    return ShellDesign.Launch.DEFAULT;
                }
            });
        };
        ACTIVE.computeIfAbsent(level,key->new ArrayList<>()).add(new ShellFlights(event,lift,launcher));
        BloomItem.broadcast.accept(level,event);
    }

    public static void tick(ServerLevel level) {
        var flights=ACTIVE.get(level);
        if (flights==null) return;
        flights.removeIf(f->f.advance(level));
        if (flights.isEmpty()) ACTIVE.remove(level);
    }

    private final Vec3 pad;
    private final BlockPos launcher;
    private final long seed;
    private final ShellDesign.Launch lift;
    private final LiftPath path;
    private final float dx,dz;
    private final int steps;
    private int age;

    private ShellFlights(BloomItem.Launch e,ShellDesign.Launch lift,BlockPos launcher) {
        this.launcher=launcher;
        pad=e.pad();
        seed=e.seed();
        this.lift=lift;
        path=new LiftPath(lift,seed);
        double slope=Math.tan(Math.toRadians(e.tilt()));
        dx=(float)(-Math.sin(Math.toRadians(e.yaw()))*slope);
        dz=(float)(Math.cos(Math.toRadians(e.yaw()))*slope);
        // Subdivide fast curves, but a straight sweep needs just one voxel traversal.
        steps=lift.path()==ShellDesign.Path.straight ? 1 :
            Math.clamp((int)Math.ceil(16*lift.turns()/lift.ticks()),2,64);
    }

    private Vec3 at(float time,int sign) {
        float h=lift.height()+lift.position(time);
        return pad.add(h*dx+path.offset(time,false,sign),h,h*dz+path.offset(time,true,sign));
    }

    private record Ray(ServerLevel level,Vec3 from,Vec3 to,BlockPos ignore) {
        BlockHitResult trace() {
            return BlockGetter.traverseBlocks(from,to,this,ShellFlights::clip,r->null);
        }
    }
    private static BlockHitResult clip(Ray ray,BlockPos pos) {
        if (pos.equals(ray.ignore) || ray.level.isOutsideBuildHeight(pos)) return null;
        var chunk=ray.level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if (chunk==null) return null;
        var state=chunk.getBlockState(pos);
        if (state.isAir()) return null;
        return state.getCollisionShape(ray.level,pos).clip(ray.from,ray.to,pos);
    }

    private boolean advance(ServerLevel level) {
        // The model can extend into the next voxel. Sweep from inside the barrel
        // so a flush ceiling or adjacent wall is caught before the visible muzzle.
        if (age==0 && launcher!=null) {
            Vec3 inside=Vec3.atCenterOf(launcher);
            var hit=new Ray(level,inside,pad,launcher).trace();
            if (hit!=null) {
                Vec3 point=hit.getLocation().subtract(pad.subtract(inside).normalize().scale(.06));
                sender.send(level,pad,new Impact(seed,point,0));
                return true;
            }
        }
        for (int i=0;i<steps;i++) {
            float start=age+(float)i/steps, end=age+(i+1f)/steps;
            double first=Double.POSITIVE_INFINITY;
            Vec3 point=null;
            for (int strand=0;strand<lift.strands();strand++) {
                int sign=strand==0?1:-1;
                Vec3 from=at(start,sign), to=at(end,sign);
                var hit=new Ray(level,from,to,age==0?launcher:null).trace();
                if (hit==null) continue;
                double length=from.distanceTo(to);
                double distance=hit.isInside()?0:from.distanceTo(hit.getLocation());
                double fraction=distance/Math.max(length,1e-8);
                if (fraction<first) {
                    first=fraction;
                    point=from.lerp(to,Math.max(0,distance-.06)/Math.max(length,1e-8));
                }
            }
            if (point!=null) {
                sender.send(level,pad,new Impact(seed,point,start+(float)first/steps));
                return true;
            }
        }
        return ++age>=lift.ticks();
    }
}
