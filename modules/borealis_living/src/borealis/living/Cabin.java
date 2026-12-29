package borealis.living;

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
 * Shared client and server geometry for the Z07.
 * Local X is right, Y is up and Z is back, in blocks. Vettura's pick APIs
 * instead use forward, right, up. The truck methods account for pitch and roll.
 */
public final class Cabin {
    private static final double RANGE = 11.0;
    private static final double PARKED_MPS = 0.15;

    private static final ResourceLocation MODEL = ResourceLocation.parse("borealis:z07");
    private Cabin() {}

    static boolean supported(ResourceLocation model) {
        return MODEL.equals(model);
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

    public static boolean inside(Player player, VetturaVehicle v) {
        if (!near(player,v)) return false;
        var p = feet(player,v);
        return Math.abs(p.x) < 2.36 && p.y >= Furniture.FLOOR-.14
            && p.y <= 6.22 && p.z >= -1.58 && p.z <= 7.95;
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
