package westwind.road.mixins;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import westwind.road.Entry;

/** Select the native transverse counter only for the egg, in both rendering and aim code. */
@Mixin(targets="galley.Kitchen",remap=false)
abstract class GalleySurface {
    @Redirect(method="hob",at=@At(value="INVOKE",target="Lnet/minecraft/resources/ResourceLocation;getNamespace()Ljava/lang/String;"))
    private static String westwind$caravan(ResourceLocation id){
        return Entry.EGG.equals(id)?"coastline":id.getNamespace();
    }
    @Redirect(method="hob",at=@At(value="INVOKE",target="Lnet/minecraft/resources/ResourceLocation;getPath()Ljava/lang/String;"))
    private static String westwind$surface(ResourceLocation id){
        return Entry.EGG.equals(id)?"sage":id.getPath();
    }
}
