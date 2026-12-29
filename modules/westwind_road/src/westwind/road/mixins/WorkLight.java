package westwind.road.mixins;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.client.renderer.LightTexture;
import westwind.road.RoomLight;

@Mixin(targets="galley.CounterView",remap=false)
abstract class WorkLight {
    @Redirect(method="draw",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/LightTexture;pack(II)I"))
    private static int westwind$light(int block,int sky,RenderLevelStageEvent event,PickupTruckEntity truck,BlockEntity tool,ItemStack food,boolean ready) {
        return LightTexture.pack(Math.max(block,RoomLight.level(truck)),sky);
    }
}
