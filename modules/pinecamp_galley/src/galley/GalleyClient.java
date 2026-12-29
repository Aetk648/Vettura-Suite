package galley;

import com.antaurora.vettura.client.radio.RadioWheel;
import com.antaurora.vettura.client.ui.HintStyle;
import com.antaurora.vettura.client.ui.HudLayout;
import com.antaurora.vettura.client.ui.KeyHint;
import com.antaurora.vettura.client.vehicle.VehicleActionWheel;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import outrider.Cabin;

@EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
public final class GalleyClient {
    private GalleyClient(){}
    private static KeyMapping cycle;
    private static boolean useDown,claimed;
    private static final Map<UUID,View> views=new HashMap<>();
    private static ClientLevel world;
    private static final class View {
        Galley.Show state,previous;
        BlockEntity tool;
        ItemStack food=ItemStack.EMPTY;
        void resolve(PickupTruckEntity truck){
            if(state==null)return;
            if("grill".equals(state.mode())){
                tool=null;
                if(previous!=state)food=Kitchen.food(truck,state.data());
            }else{
                var pos=Kitchen.anchor(truck);
                if(tool==null || !previous.mode().equals(state.mode()) || !pos.equals(tool.getBlockPos())){
                    tool=Utensils.create(state.mode(),world,pos,state.data().copy());
                }else if(previous!=state)Utensils.update(tool,state.data().copy());
                food=ItemStack.EMPTY;
            }
            previous=state;
        }
    }

    @EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
    public static final class Bindings {
        @SubscribeEvent public static void add(RegisterKeyMappingsEvent e){
            cycle=new KeyMapping("key.pinecamp_galley.next",KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_I,"key.categories.pinecamp_galley");
            e.register(cycle);
            Galley.receive=GalleyClient::accept;
        }
    }
    private static void clear(ClientLevel level){
        views.clear();world=level;useDown=false;
    }
    private static void accept(Galley.Show m){
        var level=Minecraft.getInstance().level;
        if(world!=level)clear(level);
        if(m.data()==null||!Kitchen.MODES.contains(m.mode()))return;
        views.computeIfAbsent(m.id(),k->new View()).state=m;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){clear(null);}
    @SubscribeEvent public static void unloaded(EntityLeaveLevelEvent e){
        if(e.getLevel()==world && e.getEntity() instanceof PickupTruckEntity t)views.remove(t.getUUID());
    }
    private static PickupTruckEntity focus(Minecraft mc){
        if(mc.player==null||mc.screen!=null||mc.getCameraEntity()!=mc.player||!mc.isWindowActive()
            ||VehicleActionWheel.open()||RadioWheel.open())return null;
        return Kitchen.aim(mc.player);
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();
        if(world!=mc.level)clear(mc.level);
        if(cycle==null)return;
        if(!mc.options.keyUse.isDown())useDown=false;
        boolean switchTool=false;
        while(cycle.consumeClick())switchTool=true;
        if(switchTool && focus(mc)!=null)PacketDistributor.sendToServer(new Galley.Input(true));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void use(InputEvent.InteractionKeyMappingTriggered e){
        if(!e.isUseItem()||focus(Minecraft.getInstance())==null)return;
        e.setSwingHand(false);e.setCanceled(true);
        if(e.getHand()!=InteractionHand.MAIN_HAND||useDown)return;
        useDown=true;
        PacketDistributor.sendToServer(new Galley.Input(false));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void hint(RenderGuiLayerEvent.Post e){
        if(!VanillaGuiLayers.CROSSHAIR.equals(e.getName())||cycle==null||HudLayout.promptsHidden())return;
        var mc=Minecraft.getInstance();
        if(mc.options.hideGui)return;
        var t=focus(mc);
        if(t==null)return;
        var v=views.get(t.getUUID());
        Component name=v==null?Component.literal("手持食材放上烤架"):v.state.hint();
        String title=Kitchen.label(v==null?"grill":v.state.mode());
        var g=e.getGuiGraphics();
        int x=g.guiWidth()/2,y=g.guiHeight()/2;
        if(Cabin.parked(Cabin.from(t))){
            HintStyle.draw(g,List.of(KeyHint.of(mc.options.keyUse)),name,x,y,g.guiWidth(),1);
            if(!cycle.isUnbound()){
                boolean reverse=mc.player.isShiftKeyDown();
                var icons=reverse?List.of(KeyHint.of(mc.options.keyShift),KeyHint.of(cycle)):List.of(KeyHint.of(cycle));
                HintStyle.draw(g,icons,Component.literal(title+(reverse?" · 上一个":" · 切换厨具")),x,y+24,g.guiWidth(),1);
            }
        }else HintStyle.draw(g,List.of(),Component.literal("行车中 · 加热暂停"),x,y,g.guiWidth(),1);
        HudLayout.apiHidePrompts(true);claimed=true;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void finish(RenderGuiLayerEvent.Post e){
        if(claimed&&VanillaGuiLayers.CROSSHAIR.equals(e.getName())){HudLayout.apiHidePrompts(false);claimed=false;}
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || world==null)return;
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level!=world)return;
        for(var t:world.getEntitiesOfClass(PickupTruckEntity.class,mc.player.getBoundingBox().inflate(20))){
            if(Cabin.from(t)==null)continue;
            View v=views.get(t.getUUID());
            if(v!=null)v.resolve(t);
            CounterView.draw(e,t,v==null?null:v.tool,v==null?ItemStack.EMPTY:v.food,
                v!=null && Kitchen.done(v.state.data()));
        }
    }
}
