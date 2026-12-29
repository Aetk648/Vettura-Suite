package badlands.camp;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.antaurora.vettura.api.VetturaVehicle;
import com.mojang.datafixers.util.Either;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player.BedSleepingProblem;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;
import net.neoforged.neoforge.event.entity.player.CanContinueSleepingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;

/**
 * Actual Minecraft sleep for two roof berths. Only the sleeping location
 * check changes, and only for the exact player, dimension and air position in
 * an active rest. ServerLevel still decides when enough players are asleep,
 * skips the night, handles weather and wakes everyone.
 */
public final class Bunks {
    private Bunks() {}

    // Head to the rear, feet towards the bonnet. See camp.beds() in the pack.
    private static final Vec3[] DUNE = pillows(3.059,-.10);
    private static final Vec3[] EMBER = pillows(3.129,.869);
    private static Vec3[] pillows(double surface,double z) {
        return new Vec3[]{new Vec3(-.451,surface+.045,z+.72),new Vec3(.451,surface+.045,z+.72)};
    }
    static Vec3[] beds(VetturaVehicle v) {return Cabin.dune(v)?DUNE:EMBER;}
    private static final String RECOVERY = "badlands_camp:tent_exit";
    // Server thread only. Do not retain player or vehicle objects across logouts.
    private static final Map<UUID, Rest> ACTIVE = new HashMap<>();
    private record Rest(ServerLevel level, UUID vehicle, int bed, BlockPos anchor,
                        Vec3 pillow, Vec3 exit, float yaw, float pitch) {}

    static BlockPos block(Vec3 v) {
        return BlockPos.containing(v);
    }

    private static void say(ServerPlayer p, String s) {
        p.displayClientMessage(Component.literal(s), true);
    }

    private static boolean supportsSleep(ServerLevel level) {
        var type = level.dimensionType();
        // Natural dimension, beds work, no fixed time.
        return type.natural() && type.bedWorks() && !type.hasFixedTime();
    }

    private static boolean canAdvance(ServerLevel level) {
        return level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT) && level.canSleepThroughNights();
    }

    private static boolean unsafe(ServerPlayer p, Vec3 at) {
        if (p.isCreative()) return false; // same creative exemption as ServerPlayer
        double x = at.x, y = at.y, z = at.z;
        AABB search = new AABB(x-8, y-5, z-8, x+8, y+5, z+8);
        return !p.level().getEntitiesOfClass(Monster.class, search,
            m -> m.isAlive() && m.isPreventingPlayerRest(p)).isEmpty();
    }

    private static boolean clear(ServerPlayer p, Vec3 at, double width, double height) {
        double x=at.x, y=at.y, z=at.z;
        AABB box = new AABB(x-width, y, z-width, x+width, y+height, z+width);
        // Only solid world blocks. The vehicle has its own independent wall geometry.
        return !p.level().getBlockCollisions(p, box).iterator().hasNext();
    }

    private static boolean free(ServerPlayer p, VetturaVehicle v, int bed) {
        // Check a whole horizontal sleeping body, including its head and feet.
        Vec3 head=beds(v)[bed];
        for(int i=0;i<=6;i++){
            Vec3 part=Cabin.world(v, head.add(0,0,-.26*i));
            if(!clear(p,part,.32,.51) || !p.level().getFluidState(block(part)).isEmpty())return false;
        }
        return true;
    }

    private static boolean loaded(ServerLevel level,BlockPos p) {
        return level.getChunkSource().hasChunk(p.getX()>>4,p.getZ()>>4);
    }

    private static boolean safe(ServerPlayer p,VetturaVehicle v,Vec3 pos) {
        var level=p.serverLevel();
        if(pos==null || !loaded(level,block(pos)) || !level.getWorldBorder().isWithinBounds(block(pos)))return false;
        if(v!=null){
            double[] loc=((com.antaurora.vettura.vehicle.PickupTruckEntity)v.entity()).local(pos);
            if(Math.abs(loc[1])<1.68 && Math.abs(loc[0])<3.57)return false;
        }
        if(!clear(p,pos.add(0,.004,0),.303,1.803))return false;
        AABB support=new AABB(pos.x-.21,pos.y-.092,pos.z-.21,pos.x+.21,pos.y+.002,pos.z+.21);
        if(!level.getBlockCollisions(p,support).iterator().hasNext())return false;
        for(var at:BlockPos.betweenClosed(block(pos.add(-.297,-.01,-.297)),block(pos.add(.297,1.80,.297)))){
            var s=level.getBlockState(at);
            if(s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CACTUS) || s.is(Blocks.WITHER_ROSE)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.POWDER_SNOW)
                || s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE)
                || s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || !s.getFluidState().isEmpty())return false;
        }
        return true;
    }

    /** Return to the actual spot from which the player used the ladder. If it
     * is blocked, try nearby supported positions around the ladder. */
    private static Vec3 exit(ServerPlayer p,VetturaVehicle v,Vec3 origin){
        if(safe(p,v,origin))return origin;
        var level=p.serverLevel();
        for(int range=0;range<=3;range++){
            for(int x=-range;x<=range;x++)for(int z=-range;z<=range;z++){
                if(Math.max(Math.abs(x),Math.abs(z))!=range)continue;
                for(int dy:new int[]{0,1,-1,2,-2}){
                    BlockPos near=block(origin).offset(x,dy,z);
                    if(!loaded(level,near))continue;
                    var stand=DismountHelper.findSafeDismountLocation(EntityType.PLAYER,level,near,true);
                    if(safe(p,v,stand))return stand;
                }
            }
        }
        return null;
    }

    private static void place(ServerPlayer p, Vec3 target) {
        p.setPos(target.x, target.y, target.z);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0; // no fall damage from changing berth height
    }

    private static void sync(ServerPlayer p) {
        if (p.connection != null) {
            p.connection.teleport(p.getX(), p.getY(), p.getZ(),
                               p.getYRot(), p.getXRot());
        }
    }

    static boolean occupied(VetturaVehicle v) {
        for(Rest r:ACTIVE.values())if(r.level==v.entity().level() && r.vehicle.equals(v.id()))return true;
        return false;
    }

    private static boolean ready(VetturaVehicle v){return Tent.of(v.entity()).ready(v.entity());}

    /** Two independent berths. A request always uses the first empty, clear mat. */
    static void start(ServerPlayer p, VetturaVehicle v) {
        if (p.isSleeping() || !p.isAlive() || !Cabin.canUse(p,v) || !ready(v))return;
        if (p.getSleepTimer() != 0) { say(p, "刚刚醒来，请稍等片刻"); return; }
        ServerLevel level = p.serverLevel();
        if (!supportsSleep(level)) { say(p, "这个维度不能使用车顶帐篷"); return; }
        if (!canAdvance(level)) { say(p, "当前世界规则不允许跳过夜晚"); return; }
        if (level.isDay()) { say(p, "只能在夜晚或雷暴时睡觉"); return; }
        if(!safe(p,v,p.position())) {say(p,"请站在车梯旁的安全地面上");return;}
        boolean[] taken=new boolean[2];
        for(var r:ACTIVE.values())if(r.level==level && r.vehicle.equals(v.id()))taken[r.bed]=true;
        if(taken[0] && taken[1]){say(p,"车顶帐篷的两个铺位都有人了");return;}
        int bed=-1;
        for(int i=0;i<2;i++) {
            if(!taken[i] && level.getBlockState(block(Cabin.world(v,beds(v)[i]))).isAir()
                   && free(p,v,i)){bed=i;break;}
        }
        if(bed<0){say(p,"车顶铺位被挡住了");return;}
        Vec3 at=Cabin.world(v,beds(v)[bed]);
        BlockPos anchor=block(at);
        if(unsafe(p, at)) { say(p,"附近有怪物，暂时无法入睡"); return; }
        if(EventHooks.canPlayerStartSleeping(p,anchor,Either.right(Unit.INSTANCE)).left().isPresent()){
            say(p,"现在无法使用帐篷");return;
        }
        var pick=Cabin.pick(p);
        if(p.isSleeping() || !Cabin.canUse(p,v) || !ready(v) || !level.getBlockState(anchor).isAir()
           || !safe(p,v,p.position()) || !free(p,v,bed)
           || pick==null || pick.action()!=Cabin.Action.SLEEP || !v.id().equals(pick.vehicle().id())
           || Cabin.world(v,beds(v)[bed]).distanceToSqr(at)>.01)return;
        Rest rest=new Rest(level,v.id(),bed,anchor,at,p.position(),p.getYRot(),p.getXRot());
        ACTIVE.put(p.getUUID(), rest);
        remember(p, rest);
        // The player already has a zero sleep counter. Start the sleeping
        // pose, award the ordinary stats and update the sleep quorum once.
        // This leaves the original respawn point and world blocks untouched.
        p.startSleeping(anchor);
        place(p, at);
        sync(p);
        p.awardStat(Stats.SLEEP_IN_BED);
        CriteriaTriggers.SLEPT_IN_BED.trigger(p);
        level.updateSleepingPlayerList();
        String name=bed==0?"帐篷左铺":"帐篷右铺";
        say(p, "已躺上" + name + " · 点击离开床铺即可起身");
    }

    // NeoForge fires the same event for the time and for the location.
    // Only override the missing-block result. Daybreak and mod vetoes still apply.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void location(CanContinueSleepingEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)
                || e.getProblem() != BedSleepingProblem.NOT_POSSIBLE_HERE) return;
        Rest r = ACTIVE.get(p.getUUID());
        if (r != null && r.level == p.level() && p.getSleepingPos().filter(r.anchor::equals).isPresent()
                && r.level.getBlockState(r.anchor).isAir()) e.setContinueSleeping(true);
    }

    // Check before ServerLevel evaluates its sleep quorum, including the last
    // (100th) tick of a rest. Never change the clock or other players ourselves.
    @SubscribeEvent
    public static void guard(LevelTickEvent.Pre e) {
        if (!(e.getLevel() instanceof ServerLevel level)
                || ACTIVE.isEmpty()) return;
        for (UUID id : List.copyOf(ACTIVE.keySet())) {
            Rest r = ACTIVE.get(id);
            if (r == null || r.level != level) continue;
            if (!(level.getPlayerByUUID(id) instanceof ServerPlayer p)) { ACTIVE.remove(id); continue; }
            if (!p.isSleeping() || p.getSleepingPos().filter(r.anchor::equals).isEmpty()) {
                forget(p); continue;
            }
            VetturaVehicle v = Cabin.find(p, r.vehicle);
            String reason = null;
            if (v == null || !Cabin.canUse(p, v) || !ready(v) || r.bed>=beds(v).length || p.position().distanceToSqr(r.pillow) > 4.0
                    || Cabin.world(v, beds(v)[r.bed]).distanceToSqr(r.pillow) > .10*.10) {
                reason = "车辆已移动或不可用，已起床";
            } else if (!canAdvance(level) || !supportsSleep(level)) {
                reason = "当前世界规则不允许睡觉";
            } else if (unsafe(p, r.pillow)) {
                reason = "附近出现怪物，已起床";
            } else if (!level.getBlockState(r.anchor).isAir() || !free(p,v,r.bed)) {
                reason = "床铺被挡住了，已起床";
            }
            if (reason != null) {
                p.stopSleepInBed(true, true);
                say(p, reason);
            } else {
                place(p, r.pillow);
                // Client sleeping-position metadata initially snaps to the block centre.
                if (p.getSleepTimer() == 2) sync(p);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void wake(PlayerWakeUpEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Rest r = ACTIVE.remove(p.getUUID());
        if (r == null) return;
        p.getPersistentData().remove(RECOVERY);
        if (r.level != p.level() || p.getSleepingPos().filter(r.anchor::equals).isEmpty()) return;
        // PlayerWakeUpEvent precedes LivingEntity.stopSleeping. Clear the air
        // anchor now so a newly placed real bed can never be marked unoccupied.
        p.clearSleepingPos();
        if (p.position().distanceToSqr(r.pillow) > 4.0) return; // don't undo another mod's teleport
        VetturaVehicle v = Cabin.find(p, r.vehicle);
        Vec3 to = exit(p,v,r.exit);
        if(to==null){
            // If the terrain was completely removed or enclosed while
            // resting, avoid teleporting inside a newly placed solid block.
            for(int i=0;i<=3;i++){
                Vec3 above=r.exit.add(0,i,0);
                if(clear(p,above,.30,1.802)){to=above;break;}
            }
        }
        if(to==null)return;
        place(p, to);
        p.setYRot(r.yaw);
        p.setXRot(r.pitch);
        // ServerPlayer's normal wake path synchronises the new standing position.
    }

    private static void forget(ServerPlayer p) {
        ACTIVE.remove(p.getUUID());
        p.getPersistentData().remove(RECOVERY);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && ACTIVE.containsKey(p.getUUID())) {
            if (p.isSleeping()) p.stopSleepInBed(true, true);
            forget(p);
        }
    }

    @SubscribeEvent
    public static void shutdown(ServerStoppingEvent e) {
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            if (ACTIVE.containsKey(p.getUUID()) && p.isSleeping()) p.stopSleepInBed(true, true);
        }
        ACTIVE.clear();
    }

    // Emergency recovery after a server crash or autosave while asleep. Normal
    // waking and logout erase this small marker before the next save.
    private static void remember(ServerPlayer p, Rest r) {
        CompoundTag t = new CompoundTag();
        t.putString("dim", r.level.dimension().location().toString());
        t.putDouble("x", r.exit.x);
        t.putDouble("y", r.exit.y);
        t.putDouble("z", r.exit.z);
        t.putDouble("ax", r.pillow.x);
        t.putDouble("ay", r.pillow.y);
        t.putDouble("az", r.pillow.z);
        p.getPersistentData().put(RECOVERY, t);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        CompoundTag data = p.getPersistentData();
        if (!data.contains(RECOVERY, 10)) return;
        CompoundTag t = data.getCompound(RECOVERY);
        data.remove(RECOVERY);
        if (!t.getString("dim").equals(p.level().dimension().location().toString())) return;
        Vec3 exit = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
        Vec3 pillow = new Vec3(t.getDouble("ax"), t.getDouble("ay"), t.getDouble("az"));
        if (p.position().distanceToSqr(pillow) <= 4 && pillow.distanceToSqr(exit) <= 58) {
            Vec3 stand=exit(p,Cabin.nearby(p),exit);
            if(stand==null)return;
            place(p,stand);
            sync(p);
        }
    }
}
