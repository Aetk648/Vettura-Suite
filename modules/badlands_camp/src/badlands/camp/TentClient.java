package badlands.camp;

import com.antaurora.vettura.vehicle.PickupTruckEntity;

/** Renderer inputs from the vehicle's own synced attachment. No separate world cache. */
public final class TentClient {
    private TentClient() {}
    public static float deployed(PickupTruckEntity e, float partialTick) {
        return 1-Tent.of(e).pose(e, Tent.FRAME, partialTick);
    }
    public static float privacy(PickupTruckEntity e, float partialTick) {
        return Tent.of(e).pose(e, Tent.CURTAIN, partialTick);
    }
}
