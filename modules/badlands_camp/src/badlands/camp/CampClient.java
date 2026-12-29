package badlands.camp;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
public final class CampClient {
    private CampClient(){}
    private static boolean held;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null || !mc.options.keyUse.isDown())held=false;
    }
    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void interact(InputEvent.InteractionKeyMappingTriggered event){
        if(!event.isUseItem() || event.getHand()!=InteractionHand.MAIN_HAND)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null || mc.getCameraEntity()!=mc.player || mc.screen!=null)return;
        var pick=Cabin.pick(mc.player);
        if(pick==null)return;
        event.setSwingHand(false);
        event.setCanceled(true);
        var e=pick.vehicle().entity();
        if(!held && !Tent.of(e).busy(e))Camp.request(pick);
        held=true;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void hint(RenderGuiLayerEvent.Post e) {
        if(!VanillaGuiLayers.CROSSHAIR.equals(e.getName()))return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null || mc.getCameraEntity()!=mc.player || mc.screen!=null || mc.options.hideGui)return;
        var pick=Cabin.pick(mc.player);
        if(pick!=null)NativeHint.draw(e.getGuiGraphics(),mc,pick);
    }
}
