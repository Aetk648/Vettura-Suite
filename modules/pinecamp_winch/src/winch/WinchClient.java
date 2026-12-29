package winch;

import com.antaurora.vettura.client.radio.RadioWheel;
import com.antaurora.vettura.client.ui.HintStyle;
import com.antaurora.vettura.client.ui.HudLayout;
import com.antaurora.vettura.client.ui.KeyHint;
import com.antaurora.vettura.client.vehicle.VehicleActionWheel;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
public final class WinchClient {
    private WinchClient(){}
    private static KeyMapping key,alternate,chat;
    private static ClientLevel world;
    private static boolean down,motor,claimed;
    private static int clock;
    private static Hooks.Point pick;
    private record View(Winch.State s,int time){}
    private static final Map<Integer,View> cables=new HashMap<>();

    @EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent e){
            key=new KeyMapping("key.pinecamp_winch.winch",KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_Y,"key.categories.pinecamp_winch");
            e.register(key);
            // Keep the primary binding intact. Some profiles also open AtomChat on Y.
            // Use a separately rebindable control only while the two keys coincide.
            if(net.neoforged.fml.ModList.get().isLoaded("atomchat")){
                alternate=new KeyMapping("key.pinecamp_winch.alternate",KeyConflictContext.IN_GAME,
                    InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_RIGHT_BRACKET,"key.categories.pinecamp_winch");
                e.register(alternate);
            }
            Winch.receive=WinchClient::receive;
        }
    }
    private static void receive(Winch.State s){
        if(s.stage()==0)cables.remove(s.player());
        else cables.put(s.player(),new View(s,clock));
    }
    private static void reset(){
        cables.clear();down=motor=false;clock=0;pick=null;chat=null;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){
        reset();world=null;
    }
    // A held attach key must never immediately start the motor. Require a new press.
    static int action(int stage,boolean ok,boolean shift,boolean held,boolean click,int tick){
        boolean pressing=ok&&((held&&!down)||(click&&!held));
        down=held;
        if(motor&&(!ok||!held||stage<2)){
            motor=false;
            return Winch.RELEASE;
        }
        if(pressing){
            if(shift){motor=false;return Winch.DROP;}
            if(stage<2)return Winch.PRESS;
            if(held){motor=true;return Winch.REEL;}
        }
        return motor && tick%4==0 ? Winch.REEL : 0;
    }
    private static boolean busy(Minecraft mc){
        return mc.screen!=null||!mc.isWindowActive()||mc.player==null||mc.player.isSpectator()
            ||mc.player.isSleeping()||!mc.player.isAlive()||mc.getCameraEntity()!=mc.player
            ||RadioWheel.open()||VehicleActionWheel.open();
    }
    private static PickupTruckEntity truck(int id){
        return world!=null&&world.getEntity(id) instanceof PickupTruckEntity v&&!v.isRemoved()?v:null;
    }
    private static boolean chatConflict(KeyMapping binding){
        return chat!=null && !chat.isUnbound() && binding.getKey().equals(chat.getKey())
            && binding.getKeyModifier()==chat.getKeyModifier();
    }
    private static KeyMapping control(){
        if(key==null || key.isUnbound())return null;
        if(alternate==null || !chatConflict(key))return key;
        return alternate.isUnbound() || chatConflict(alternate) ? null : alternate;
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        Minecraft mc=Minecraft.getInstance();
        if(world!=mc.level){
            reset();world=mc.level;
            if(world!=null&&alternate!=null)for(var k:mc.options.keyMappings){
                if(k.getName().equals("key.atomchat.open")){chat=k;break;}
            }
        }
        if(world==null||mc.player==null||key==null)return;
        clock++;
        cables.values().removeIf(v->clock-v.time>45);
        var view=cables.get(mc.player.getId());
        int stage=view==null?0:view.s.stage();
        var button=control();
        boolean click=false;
        while(key.consumeClick())if(button==key)click=true;
        if(alternate!=null)while(alternate.consumeClick())if(button==alternate)click=true;
        boolean ok=button!=null&&!busy(mc);
        boolean held=button!=null&&button.isDown();
        pick=null;
        if(ok&&!mc.player.isPassenger()&&stage<2){
            var source=stage==1?truck(view.s.truck()):null;
            if(stage==0||source!=null)pick=Hooks.pick(mc.player,source);
        }
        int op=action(stage,ok,mc.options.keyShift.isDown()||mc.player.isShiftKeyDown(),held,click,clock);
        if(op!=0)PacketDistributor.sendToServer(new Winch.Input(op));
    }
    private static Vec3 hand(Player p,float f){
        Vec3 look=p.getViewVector(f);
        Vec3 right=look.cross(new Vec3(0,1,0)).normalize();
        return p.getEyePosition(f).add(look.scale(.52)).add(right.scale(.29)).add(0,-.34,0);
    }
    static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES||world==null||cables.isEmpty())return;
        float f=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        for(View v:cables.values()){
            var s=v.s;
            var a=truck(s.truck());
            if(a==null)continue;
            var anchor=Hooks.nose(a);
            if(anchor==null)continue;
            Vec3 start=anchor.frame(f),end;
            if(s.stage()==1){
                if(!(world.getEntity(s.player()) instanceof Player p))continue;
                end=hand(p,f);
            }else{
                var b=truck(s.target());
                if(b==null)continue;
                end=new Hooks.Point(b,s.forward(),s.up()).frame(f);
                if(b.vehicleType()!=null && s.forward()==Hooks.BRIDLE.forward()
                        && (Hooks.CARRIER.equals(b.vehicleType().id)||Hooks.ATLAS.equals(b.vehicleType().id))){
                    for(int side=-1;side<=1;side+=2)
                        CableRenderer.draw(e,end,b.framePoint(5.557,side*.733,1.012,f),true,false);
                }
            }
            if(start.distanceToSqr(end)<24*24)CableRenderer.draw(e,start,end,s.stage()==3,s.stage()==1);
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void prompt(RenderGuiLayerEvent.Post event){
        if(!VanillaGuiLayers.CROSSHAIR.equals(event.getName())||world==null)return;
        var button=control();
        if(button==null)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||mc.options.hideGui||HudLayout.promptsHidden()||busy(mc))return;
        View view=cables.get(mc.player.getId());
        if(view==null&&pick==null)return;
        boolean drop=view!=null&&(mc.options.keyShift.isDown()||mc.player.isShiftKeyDown());
        String label;
        if(view==null)label=pick.crane()?"取吊钩 · 展开支腿":pick.grappler()?"取抓臂救援钩":"取出绞盘钩";
        else if(drop)label="收回钢缆";
        else if(view.s.stage()==1)label=pick==null?"瞄准待救车前杠或后杠":"挂上钢缆";
        else{
            var s=view.s;
            var src=truck(s.truck());var dst=truck(s.target());
            if(src==null||dst==null)return;
            var to=new Hooks.Point(dst,s.forward(),s.up());
            var anchor=Hooks.nose(src);
            if(anchor==null)return;
            double d=anchor.pos().distanceTo(to.pos());
            label=(s.stage()==3?"松开即停":"按住收绳")+" · "+String.format(Locale.ROOT,"%.1f 米",d);
        }
        var g=event.getGuiGraphics();
        var icons=drop?List.of(KeyHint.of(mc.options.keyShift),KeyHint.of(button)):List.of(KeyHint.of(button));
        HintStyle.draw(g,icons,Component.literal(label),g.guiWidth()/2,g.guiHeight()/2,g.guiWidth(),1f);
        HudLayout.apiHidePrompts(true);claimed=true;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void finish(RenderGuiLayerEvent.Post event){
        if(claimed&&VanillaGuiLayers.CROSSHAIR.equals(event.getName())){
            HudLayout.apiHidePrompts(false);claimed=false;
        }
    }
}
