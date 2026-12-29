package sandline;
import com.antaurora.vettura.client.radio.RadioWheel;
import com.antaurora.vettura.client.ui.HintStyle;
import com.antaurora.vettura.client.ui.HudLayout;
import com.antaurora.vettura.client.ui.KeyHint;
import com.antaurora.vettura.client.vehicle.VehicleActionWheel;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
public final class Client {
    static KeyMapping key;
    static PickupTruckEntity hover;
    static boolean claimed,down;
    @SubscribeEvent public static void register(RegisterKeyMappingsEvent e){
        key=new KeyMapping("key.pinecamp_hitch.use",KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_I,"key.categories.pinecamp_hitch");
        e.register(key);
        Hitch.receive=Towbar::receive;
        Hitch.frontLink=Towbar::linked;
    }
    static boolean quick(Minecraft mc){
        return mc.player.isCreative()&&hover!=null&&Hitch.pin(hover)<0
            &&(mc.options.keyShift.isDown()||mc.player.isShiftKeyDown());
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        hover=null;
        if(key==null)return;
        boolean click=false;
        while(key.consumeClick())click=true;
        boolean press=!down&&(key.isDown()||click);
        down=key.isDown();
        if(mc.screen!=null||mc.player==null||!mc.isWindowActive()||mc.player.isSleeping()||mc.player.isPassenger()||
           mc.player.isSpectator()||!mc.player.isAlive()||mc.getCameraEntity()!=mc.player||RadioWheel.open()||VehicleActionWheel.open())return;
        hover=Hitch.pick(mc.player);
        if(press&&hover!=null)PacketDistributor.sendToServer(new Hitch.Toggle(quick(mc)));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void draw(RenderGuiLayerEvent.Post e){
        var mc=Minecraft.getInstance();
        if(!VanillaGuiLayers.CROSSHAIR.equals(e.getName())||mc.player==null||mc.screen!=null||mc.options.hideGui||
              HudLayout.promptsHidden()||key==null||key.isUnbound()||hover==null||hover.isRemoved())return;
        boolean quick=quick(mc);
        var icons=quick?List.of(KeyHint.of(mc.options.keyShift),KeyHint.of(key)):List.of(KeyHint.of(key));
        var g=e.getGuiGraphics();
        HintStyle.draw(g,icons,Component.literal(quick?"生成"+Couplings.title(Couplings.quickModel(mc.player,hover)):Postline.semi(hover)?"鞍座挂接 / 摘挂":"挂接 / 摘挂"),g.guiWidth()/2,g.guiHeight()/2,g.guiWidth(),1f);
        HudLayout.apiHidePrompts(true);claimed=true;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void finish(RenderGuiLayerEvent.Post e){
        if(claimed&&VanillaGuiLayers.CROSSHAIR.equals(e.getName())){
            HudLayout.apiHidePrompts(false);claimed=false;
        }
    }
}
