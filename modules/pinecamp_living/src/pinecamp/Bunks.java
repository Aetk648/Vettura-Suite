package pinecamp;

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
import net.minecraft.world.entity.Entity;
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
 * Actual Minecraft sleep for one to four vehicle berths. Only the sleeping location
 * check changes, and only for the exact player, dimension and air position in
 * an active rest. ServerLevel still decides when enough players are asleep,
 * skips the night, handles weather and wakes everyone.
 */
public final class Bunks {
    private Bunks() {}

    static final Vec3[] PILLOWS = {
        new Vec3(-.50, 1.49, 3.23), new Vec3(-.50, 2.55, -1.00)
    };
    private static final Vec3[] SHORT_BEDS={new Vec3(-.681,1.436,.568),new Vec3(-.535,2.486,-.659)};
    private static final Vec3[] REAR_ONLY = { PILLOWS[0] };
    private static final Vec3[] BUS_BEDS = { PILLOWS[0], new Vec3(-.78,1.30,-.09), new Vec3(.78,1.30,-.09) };
    private static final Vec3[] ROADCREW_BEDS = { PILLOWS[0], new Vec3(-.758,1.395,-1.866) };
    private static final double[] ROADCREW_AISLE_Z = {2.04, -1.32, 1.42, -.44};
    static Vec3[] beds(VetturaVehicle v) {
        int polar=PolarCabin.id(v);
        if (polar>=0) return PolarCabin.beds(polar);
        if (Cabin.compact(v)) return SHORT_BEDS;
        if (Cabin.bus(v)) return BUS_BEDS;
        if (Cabin.roadcrew(v)) return ROADCREW_BEDS;
        return Cabin.hasLoft(v) ? PILLOWS : REAR_ONLY;
    }
    private static final double[] AISLE_Z = {2.04, .83, 1.42, .46};
    private static final double[] BUS_AISLE_Z = {2.04, -.82, -1.50, .83};
    private static final String RECOVERY = "pinecamp_living:exit_bunk";
    // Server thread only. Do not retain player or vehicle objects across logouts.
    private static final Map<UUID, Rest> ACTIVE = new HashMap<>();
    private record Rest(ServerLevel level, UUID vehicle, int bed, BlockPos anchor,
                        Vec3 pillow, Vec3 aisle, Vec3 origin, float yaw, float pitch) {}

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

    private static Vec3 aisle(ServerPlayer p, VetturaVehicle vehicle, int bed) {
        int polar=PolarCabin.id(vehicle);
        double[] exits=polar>=0 ? PolarCabin.aisle(polar) : Cabin.bus(vehicle) ? BUS_AISLE_Z : Cabin.roadcrew(vehicle) ? ROADCREW_AISLE_Z : AISLE_Z;
        for (int i=0; i<exits.length; i++) {
            double z = exits[i ^ bed];
            Vec3 to = Cabin.world(vehicle, new Vec3(0, polar>=0 ? PolarCabin.floor(polar)+.032 : .72, z));
            if (clear(p, to, .30, 1.80)) return to;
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

    /** Called on the server thread after validating the in-cabin furniture hit. */
    public static void start(ServerPlayer p, Entity vehicle, int bed) {
        if (bed < 0 || p.isSleeping() || !p.isAlive()) return;
        if (p.getSleepTimer() != 0) { say(p, "刚刚醒来，请稍等片刻"); return; }
        VetturaVehicle v = Cabin.from(vehicle);
        if (v == null || !Cabin.canUse(p, v)) {
            say(p, "请停稳房车，站在车厢内使用床铺"); return;
        }
        if (bed >= beds(v).length) return;
        ServerLevel level = p.serverLevel();
        if (!supportsSleep(level)) { say(p, "这个维度不能使用房车床铺"); return; }
        if (!canAdvance(level)) { say(p, "当前世界规则不允许跳过夜晚"); return; }
        Vec3 at = Cabin.world(v, beds(v)[bed]);
        BlockPos anchor = block(at);
        Vec3 exit = aisle(p, v, bed);
        if (exit == null || !level.getBlockState(anchor).isAir() || !clear(p, at, .15, .24)) {
            say(p, "床铺或过道被挡住了"); return;
        }
        for (Rest r : ACTIVE.values()) {
            if (r.level == level && r.bed == bed && r.vehicle.equals(v.id())) {
                say(p, "这个床铺已有人使用"); return;
            }
        }
        if (unsafe(p, at)) { say(p, "附近有怪物，暂时无法入睡"); return; }
        // NeoForge's non-block path skips the ordinary bed checks. Supply
        // those ourselves, then let normal CanPlayerSleepEvent listeners veto.
        if (level.isDay()) {
            say(p, "只能在夜晚或雷暴时睡觉"); return;
        }
        if (EventHooks.canPlayerStartSleeping(p, anchor, Either.right(Unit.INSTANCE)).left().isPresent()) {
            say(p, "现在无法使用床铺"); return;
        }
        // A listener may have moved the player or replaced the air block.
        if (p.isSleeping() || !Cabin.canUse(p, v) || bed>=beds(v).length || !level.getBlockState(anchor).isAir()) return;
        if (Cabin.world(v, beds(v)[bed]).distanceToSqr(at) > .01) return;
        Rest rest = new Rest(level, v.id(), bed, anchor, at, exit, p.position(), p.getYRot(), p.getXRot());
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
        String name=PolarCabin.id(v)>=0 ? PolarCabin.bedName(bed) : bed==0 ? (Cabin.compact(v) ? "沙发床" : "后床")
                : Cabin.bus(v) ? (bed==1 ? "左侧单人床" : "右侧单人床")
                : Cabin.roadcrew(v) ? "靠窗单人床" : "额头床";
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
            if (v == null || !Cabin.canUse(p, v) || r.bed>=beds(v).length || p.position().distanceToSqr(r.pillow) > 4.0
                    || Cabin.world(v, beds(v)[r.bed]).distanceToSqr(r.pillow) > .10*.10) {
                reason = "房车已移动或不可用，已起床";
            } else if (!canAdvance(level) || !supportsSleep(level)) {
                reason = "当前世界规则不允许睡觉";
            } else if (unsafe(p, r.pillow)) {
                reason = "附近出现怪物，已起床";
            } else if (!level.getBlockState(r.anchor).isAir() || !clear(p, r.pillow, .15, .24)) {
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
        Vec3 to = v != null && r.bed<beds(v).length && Cabin.world(v, beds(v)[r.bed]).distanceToSqr(r.pillow) <= 1.0
                ? aisle(p, v, r.bed) : null;
        if (to == null) to = clear(p, r.aisle, .30, 1.80) ? r.aisle : r.origin;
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
        t.putDouble("x", r.aisle.x);
        t.putDouble("y", r.aisle.y);
        t.putDouble("z", r.aisle.z);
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
        if (p.position().distanceToSqr(pillow) <= 4 && pillow.distanceToSqr(exit) <= 25
                && clear(p, exit, .30, 1.80)) {
            place(p, exit);
            sync(p);
        }
    }
}
