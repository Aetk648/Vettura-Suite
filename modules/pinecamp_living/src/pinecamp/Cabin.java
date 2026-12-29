package pinecamp;

import java.util.UUID;
import com.antaurora.vettura.api.VetturaApi;
import com.antaurora.vettura.api.VetturaVehicle;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Shared client and server geometry for all supported campers.
 * Local X is right, Y is up and Z is back, in blocks. Vettura's pick APIs
 * instead use forward, right, up. The truck methods account for pitch and roll.
 */
public final class Cabin {
    public static final String MODEL = "pinecamp:sundown";
    public static final String E450 = "rescuecamp:e450";
    public static final String C4500 = "rescuecamp:c4500";
    public static final String BUS = "frostline:bus15";
    private static final ResourceLocation BUS_ID = ResourceLocation.parse(BUS);
    private static final ResourceLocation SUNDOWN_ID = ResourceLocation.parse(MODEL);
    private static final ResourceLocation E450_ID = ResourceLocation.parse(E450);
    private static final ResourceLocation C4500_ID = ResourceLocation.parse(C4500);
    public static final String CHALET = "trailmates:chalet76", GRANDE = "trailmates:grande77";
    private static final ResourceLocation CHALET_ID = ResourceLocation.parse(CHALET);
    private static final ResourceLocation GRANDE_ID = ResourceLocation.parse(GRANDE);

    private static final java.util.Set<ResourceLocation> ROADCREW = java.util.Set.of(
        ResourceLocation.parse("roadcrew:if6"), ResourceLocation.parse("roadcrew:school"),
        ResourceLocation.parse("roadcrew:sunliner"), ResourceLocation.parse("roadcrew:grove142"));
    static boolean roadcrew(VetturaVehicle v) {
        return v!=null && v.model()!=null && ROADCREW.contains(v.model());
    }
    static boolean compact(ResourceLocation model) {
        return CHALET_ID.equals(model) || GRANDE_ID.equals(model);
    }
    static boolean compact(VetturaVehicle v) {
        return v != null && compact(v.model());
    }
    static boolean bus(VetturaVehicle v) {
        return v != null && BUS_ID.equals(v.model());
    }
    private static final double RANGE = 7.0;
    private static final double PARKED_MPS = 0.15;

    private Cabin() {}

    static boolean supported(ResourceLocation model) {
        return SUNDOWN_ID.equals(model) || E450_ID.equals(model) || C4500_ID.equals(model)
            || BUS_ID.equals(model) || PolarCabin.id(model)>=0 || compact(model) || (model!=null && ROADCREW.contains(model));
    }

    /** Only the original Sundown and the compact campers have a raised bunk. */
    static boolean hasLoft(VetturaVehicle v) {
        return v != null && (SUNDOWN_ID.equals(v.model()) || compact(v));
    }

    public static boolean matches(VetturaVehicle v) {
        return v != null && v.valid() && v.entity() instanceof PickupTruckEntity
            && supported(v.model());
    }

    /** Resolves a truck or any of its Vettura hitboxes. Null means no matching vehicle. */
    public static VetturaVehicle from(Entity entity) {
        if (entity == null || entity.isRemoved()) return null;
        return VetturaApi.vehicle(entity).filter(Cabin::matches).orElse(null);
    }

    public static boolean near(Player player, VetturaVehicle v) {
        return player != null && matches(v) && player.level() == v.entity().level()
            && player.distanceToSqr(v.entity()) <= RANGE * RANGE;
    }

    /** Only loaded trucks in the player's dimension and immediate surroundings. */
    public static VetturaVehicle find(Player player, UUID id) {
        if (player == null || id == null) return null;
        if (player.level() instanceof ServerLevel server) {
            VetturaVehicle v = from(server.getEntity(id));
            return near(player, v) && id.equals(v.id()) ? v : null;
        }
        return scan(player, id);
    }

    /** Prefer the vehicle the player occupies when several campers are parked together. */
    public static VetturaVehicle nearby(Player player) {
        return player == null ? null : scan(player, null);
    }

    private static VetturaVehicle scan(Player player, UUID id) {
        VetturaVehicle best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        var area = player.getBoundingBox().inflate(RANGE);
        for (PickupTruckEntity truck : player.level().getEntitiesOfClass(PickupTruckEntity.class, area)) {
            if (id != null && !id.equals(truck.getUUID())) continue;
            VetturaVehicle v = from(truck);
            if (!near(player, v)) continue;
            if (id != null) return v;
            double score = player.distanceToSqr(truck) + (inside(player, v) ? 0 : RANGE * RANGE);
            if (score < bestScore) {
                best = v;
                bestScore = score;
            }
        }
        return best;
    }

    private static PickupTruckEntity truck(VetturaVehicle v) {
        return (PickupTruckEntity) v.entity();
    }

    static Vec3 fromAxes(double[] fru) {
        return new Vec3(fru[1], fru[2], -fru[0]);
    }

    public static Vec3 local(VetturaVehicle v, Vec3 world) {
        return fromAxes(truck(v).local(world));
    }

    public static Vec3 world(VetturaVehicle v, Vec3 local) {
        return truck(v).point(-local.z, local.x, local.y);
    }

    public static Vec3 feet(Player player, VetturaVehicle v) {
        return local(v, player.position());
    }

    public static Vec3 eyes(Player player, VetturaVehicle v) {
        return local(v, truck(v).viewEye(player));
    }

    public static Vec3 look(Player player, VetturaVehicle v) {
        return fromAxes(truck(v).localDir(player.getLookAngle()));
    }

    /** An interior-only filter. Excludes the roof, hood, outside step and underbody. */
    static boolean within(Vec3 point, boolean loft) {
        double x = Math.abs(point.x), y = point.y, z = point.z;
        boolean room = x <= 1.105 && z >= 0.18 && z <= 3.82 && y >= 0.54 && y <= 3.10;
        boolean cab = x <= 0.98 && z >= -1.30 && z <= 0.18 && y >= 0.44 && y <= 2.12;
        boolean bunk = loft && x <= 1.105 && z >= -2.05 && z <= 0.25 && y >= 2.25 && y <= 3.10;
        return room || cab || bunk;
    }

    public static boolean inside(Player player, VetturaVehicle v) {
        if (!near(player,v)) return false;
        Vec3 at=feet(player,v);
        int polar=PolarCabin.id(v);
        if (polar>=0) return PolarCabin.inside(polar,at);
        if (bus(v))return inBus(at);
        if (roadcrew(v))return inRoadcrew(at);
        if (!compact(v))return within(at,hasLoft(v));
        return Math.abs(at.x)<=1.03 && ((at.z>=.17 && at.z<=2.72 && at.y>=.54 && at.y<=2.79)
            || (at.z>=-1.3 && at.z<=.17 && at.y>=.44 && at.y<=2.125 && Math.abs(at.x)<=.98)
            || (at.z>=-1.36 && at.z<=.24 && at.y>=2.23 && at.y<=2.79));
    }

    static boolean inRoadcrew(Vec3 at) {
        if (at.z < -2.37) return Math.abs(at.x) <= 1.036 && at.z >= -3.875 && at.y >= .64 && at.y <= 2.53;
        return Math.abs(at.x) <= 1.105 && at.z <= 3.82 && at.y >= .54 && at.y <= 3.10;
    }
    static boolean inBus(Vec3 at) {
        return Math.abs(at.x)<=1.12 && at.z>=-5.60 && at.z<=3.82 && at.y>=.54 && at.y<=3.10;
    }

    /** Follow Vettura's lock rules, but never let spectators operate furniture. */
    public static boolean allowed(Player player, VetturaVehicle v) {
        return player != null && player.isAlive() && !player.isSpectator() && matches(v)
            && (!v.locked() || player.isCreative() || v.hasAccess(player.getUUID()));
    }

    /** Vettura reports total displacement per tick converted to m/s, including reverse. */
    public static double speed(VetturaVehicle v) {
        return matches(v) ? Math.abs(v.speed()) : Double.POSITIVE_INFINITY;
    }

    public static boolean parked(VetturaVehicle v) {
        return speed(v) <= PARKED_MPS && !truck(v).tipped() && !v.wrecked();
    }

    /** Recheck on the server before reading or changing shared furniture state. */
    public static boolean canUse(Player player, VetturaVehicle v) {
        return inside(player, v) && !player.isPassenger() && allowed(player, v) && parked(v);
    }
}
