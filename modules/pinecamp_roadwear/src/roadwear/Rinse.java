package roadwear;

import com.antaurora.vettura.api.VetturaApi;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vettura.vehicle.VehicleDamage;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * A parked, intact vehicle might never offer Vettura's body job. Allow the same
 * slow visual reset with a wet sponge. No custom key, inventory edits, repair,
 * ray packet or fake damage. Reuse the game's normal entity interaction.
 */
public final class Rinse {
    private Rinse(){}
    public static boolean holding(Player p){
        return !p.isPassenger() && p.isShiftKeyDown() && p.getMainHandItem().is(Items.WET_SPONGE)
                && !p.isSpectator() && p.isAlive();
    }
    private static void info(Player p,String key){
        p.displayClientMessage(Component.translatable("message.pinecamp_roadwear."+key),true);
    }
    public static void start(Player p,Entity vehicle,boolean parked){
        if(!(p instanceof ServerPlayer) || !holding(p) || !vehicle.isAddedToLevel() || vehicle.isRemoved()
                || vehicle.level()!=p.level())return;
        if(!parked||vehicle.isVehicle()){info(p,"park");return;}
        if(vehicle instanceof PickupTruckEntity t){
            if(Roadwear.debris(t))return;
            var rv=VetturaApi.vehicle(t).orElseThrow();
            if(rv.locked()&&!rv.hasAccess(p.getUUID()) && !rv.hasKey(p)){info(p,"locked");return;}
            var damage=t.damage();
            if(Finish.deficit(damage.body())>0){info(p,"repair");return;}
            for(var z:VehicleDamage.Zone.values())
                if(Finish.deficit(damage.zone(z))>0){info(p,"repair");return;}
        }
        var f=Roadwear.finish(vehicle);
        if(f.washingTicks()>0 || Roadwear.weather(vehicle).washing()){info(p,"busy");return;}
        if(f.drivingTicks()==0 && !Roadwear.weather(vehicle).soiled()){info(p,"clean");return;}
        Roadwear.wash(vehicle);
        info(p,"started");
    }
    private static boolean handle(PlayerInteractEvent e,Entity target){
        var p=e.getEntity();
        if(e.getHand()!=InteractionHand.MAIN_HAND || !holding(p))return false;
        var rv=VetturaApi.vehicle(target).orElse(null);
        if(rv==null || !(rv.entity() instanceof PickupTruckEntity t) || t.vehicleType()==null || Roadwear.debris(t))return false;
        if(!p.level().isClientSide)start(p,t,Math.abs(t.speed())<.08);
        return true;
    }
    @SubscribeEvent public static void interact(PlayerInteractEvent.EntityInteract e){
        if(handle(e,e.getTarget())){e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);}
    }
    @SubscribeEvent public static void precise(PlayerInteractEvent.EntityInteractSpecific e){
        if(handle(e,e.getTarget())){e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);}
    }
}
