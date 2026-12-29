package pinecamp;

import com.antaurora.vettura.api.VetturaVehicle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Client-only pose correction. A berth has no horizontal BedBlock.FACING. */
@EventBusSubscriber(modid=suite.VetturaSuite.ID, value=Dist.CLIENT)
public final class BunkView {
    private BunkView() {}

    private record Berth(VetturaVehicle v, Vec3 pillow) {}

    private static Berth sleepingIn(Player p) {
        if (!p.isSleeping()) return null;
        BlockPos anchor = p.getSleepingPos().orElse(null);
        if (anchor == null || !p.level().getBlockState(anchor).isAir()) return null;
        VetturaVehicle v = Cabin.nearby(p);
        if (v == null || !Cabin.parked(v)) return null;
        for (Vec3 pillow : Bunks.beds(v)) {
            Vec3 at = Cabin.world(v, pillow);
            if (p.position().distanceToSqr(at) < (PolarCabin.id(v)>=0 ? .21 : 1.6) && Bunks.block(at).equals(anchor))
                return new Berth(v, pillow);
        }
        return null;
    }

    private static boolean single(Berth b){return Cabin.bus(b.v) && b.pillow.z<.15;}
    private static boolean headForward(Berth b){
        return PolarCabin.id(b.v)>=0 || (Cabin.compact(b.v) && b.pillow.y<2) || (Cabin.roadcrew(b.v) && b.pillow.z<0);
    }
    private static Vector3f toFeet(Berth b){
        if(single(b))return axis(b.v,0,0,-1);
        return headForward(b)?axis(b.v,0,0,1):axis(b.v,1,0,0);
    }
    private static Vector3f axis(VetturaVehicle v, double x, double y, double z) {
        Vec3 a = Cabin.world(v, new Vec3(x,y,z));
        Vec3 b = Cabin.world(v, Vec3.ZERO);
        return new Vector3f((float)(a.x-b.x), (float)(a.y-b.y),
                            (float)(a.z-b.z)).normalize();
    }

    // The vanilla fallback for an air position is Direction.UP. In that case
    // the renderer leaves the feet at the anchor and points the head west.
    // Move the rendered feet to the end of the mattress and align local +X
    // along the sleeper. Bus singles have their pillows at the rear.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void pose(RenderPlayerEvent.Pre e) {
        Player p = e.getEntity();
        Berth b = sleepingIn(p);
        if (b == null) return;
        Vec3 feet = Cabin.world(b.v, single(b) ? b.pillow.add(0,.021,-1.618)
                    : headForward(b) ? b.pillow.add(0,.021,1.618) : new Vec3(.87,b.pillow.y+.155,b.pillow.z));
        Vec3 from = p.getPosition(e.getPartialTick());
        Vector3f right = toFeet(b);
        Vector3f up = axis(b.v,0,1,0);
        Vector3f back = new Vector3f(right).cross(up).normalize();
        var stack = e.getPoseStack();
        stack.translate(feet.x-from.x, feet.y-from.y, feet.z-from.z);
        stack.mulPose(new Quaternionf().setFromNormalized(new Matrix3f(right, up, back)));
    }

    @SubscribeEvent
    public static void view(ViewportEvent.ComputeCameraAngles e) {
        if (e.getCamera().isDetached() || !(e.getCamera().getEntity() instanceof Player p)) return;
        Berth b = sleepingIn(p);
        if (b == null) return;
        Vector3f right = toFeet(b);
        e.setYaw((float)Math.toDegrees(Math.atan2(-right.x, right.z)));
        e.setPitch(-6);
    }
}
