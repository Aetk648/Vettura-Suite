package wayfarer.coupling;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import sandline.Hitch;

/**
 * A compliant vertical constraint for the short tandem axle WW139. The
 * optional link only works on this specific set of towing combinations.
 * The original hitch remains responsible for coupling, separation,
 * interlocks, lighting, horizontal motion and the turn angle.
 */
public final class EggLink {
    private static final String MATE = "sandline:mate";
    private static final ResourceLocation EGG = ResourceLocation.parse("westcamp:ww139_egg");
    private static final Set<String> CARS = Set.of(
        "xtrail", "xtrail_surf", "xtrail_glide", "expedition", "expedition_camp", "expedition_xlt",
        "k5", "k5_sport", "k5_river", "k5_open", "k5_silverado",
        "s10", "s10_sport", "s10_tahoe", "s10_market", "s10_four", "s10_court"
    );
    private final Set<PickupTruckEntity> eggs = Collections.newSetFromMap(new WeakHashMap<>());

    public EggLink() {
        NeoForge.EVENT_BUS.register(this);
    }

    private static boolean isEgg(PickupTruckEntity trailer) {
        return trailer.vehicleType() != null && EGG.equals(trailer.vehicleType().id);
    }

    @SubscribeEvent
    public void onLoad(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel &&
            event.getEntity() instanceof PickupTruckEntity t && isEgg(t)) eggs.add(t);
    }

    @SubscribeEvent
    public void onUnload(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel &&
            event.getEntity() instanceof PickupTruckEntity t) eggs.remove(t);
    }

    @SubscribeEvent
    public void onClose(ServerStoppedEvent event) {
        eggs.clear();
    }

    // After the horizontal hitch pass and its ordinary safety checks.
    @SubscribeEvent(priority = EventPriority.LOW)
    public void afterLink(ServerTickEvent.Pre event) {
        for (var t : eggs) {
            if (t.isRemoved() || !isEgg(t) || !(t.level() instanceof ServerLevel world)) continue;
            var tag = t.getPersistentData();
            if (!tag.hasUUID(MATE) || !(world.getEntity(tag.getUUID(MATE)) instanceof PickupTruckEntity car)
                    || car.isRemoved() || car.vehicleType() == null || !Hitch.paired(car,t)) continue;
            var id = car.vehicleType().id;
            if (!"wayfarer".equals(id.getNamespace()) || !CARS.contains(id.getPath())) continue;
            steady(car,t);
        }
    }

    private static void steady(PickupTruckEntity car, PickupTruckEntity trailer) {
        var a = car.devPhysics();
        var b = trailer.devPhysics();
        if (a == null || b == null || a.fault != null || b.fault != null ||
            car.tipped() || trailer.tipped()) return;
        if (car.forwardSpeed() >= -.015 && trailer.forwardSpeed() >= -.015) return;
        var anchor = Hitch.end(car);
        var eye = Hitch.end(trailer);
        if (anchor.subtract(eye).horizontalDistanceSqr() > .55 * .55) return;

        // The pitch axis in world coordinates is perpendicular to the
        // horizontal vector from the trailer centre of mass to its eye.
        double x = eye.x - b.com.x, z = eye.z - b.com.z;
        double arm2 = x*x + z*z;
        if (!(arm2 > 4.0 && arm2 < 36.0)) return;
        double upCar = a.v.y + a.w.z*(anchor.x-a.com.x) - a.w.x*(anchor.z-a.com.z);
        double upEye = b.v.y + b.w.z*x - b.w.x*z;
        double gap = eye.y - anchor.y;
        // Allow the normal static ride-height difference. Only compensate
        // relative vertical velocity and the excursion beyond this slack.
        double excess = gap - Math.clamp(gap, -.055, .055);
        double delta = .88 * (upEye - upCar + 7.0*excess) / Math.sqrt(arm2);
        if (!Double.isFinite(delta)) return;
        double impulse = Math.clamp(delta, -.23, .23) / Math.sqrt(arm2);
        b.w.x += impulse*z;
        b.w.z -= impulse*x;
    }
}
