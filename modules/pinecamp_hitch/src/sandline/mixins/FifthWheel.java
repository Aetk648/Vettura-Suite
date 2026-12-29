package sandline.mixins;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vettura.vehicle.VehicleColliders;
import com.antaurora.vettura.vehicle.physics.LevelVehicleWorld;
import com.antaurora.vettura.vehicle.physics.VehicleWorld;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import sandline.Hitch;

/** Only the linked pair shares a collision group. Ground, blocks, other
 * vehicles, other pairs and detached trailers retain their normal contact. */
@Mixin(value=LevelVehicleWorld.class,remap=false)
abstract class FifthWheel {
    @Redirect(method="solid",at=@At(value="INVOKE",
        target="Lcom/antaurora/vettura/vehicle/VehicleColliders;pushOut(Lnet/minecraft/world/level/Level;DDDLcom/antaurora/vettura/vehicle/VehicleColliders$Collider;Lcom/antaurora/vettura/vehicle/physics/VehicleWorld$Push;)Z"))
    private boolean postline$pairedContact(Level level,double x,double y,double z,VehicleColliders.Collider self,VehicleWorld.Push push){
        if(!(self instanceof PickupTruckEntity unit)||!Hitch.isArticulated(unit))
            return VehicleColliders.pushOut(level,x,y,z,self,push);
        if(self.ghost())return false;
        return VehicleColliders.pushOut(level,x,y,z,other->other==self||other.ghost()
             || (other instanceof PickupTruckEntity candidate && Hitch.sharesPin(unit,candidate)),push);
    }
}
