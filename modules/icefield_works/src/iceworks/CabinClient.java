package iceworks;

import com.antaurora.vettura.api.VetturaVehicle;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
public final class CabinClient {
    private CabinClient(){}
    private static final class Motion {
        int bits;
        final float[] position=new float[Furniture.DRAWERS];
        final float[] last=new float[Furniture.DRAWERS];
        boolean advance() {
            boolean done=bits==0;
            for(int i=0;i<position.length;i++){
                float f=last[i]=position[i];
                position[i]=(bits&(1<<i))!=0 ? Math.min(1,f+.20f) : Math.max(0,f-.20f);
                done&=f==0;
            }
            return done;
        }
    }
    private static final Map<UUID,Motion> MOTION=new HashMap<>();
    private static final ResourceLocation CAB=ResourceLocation.fromNamespaceAndPath(Living.ID,"textures/at44.png");
    private static KeyMapping actionKey;
    private static final float[][][] GEOMETRY=geometry();
    private static VetturaVehicle area;
    private static int target=-1, cooldown;
    private static KeyMapping heldUse;
    private static int mask(UUID id) { Motion m=MOTION.get(id); return m==null?0:m.bits; }

    @EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent public static void add(RegisterKeyMappingsEvent event) {
            // Construct on the registration thread, after Minecraft has initialised its key map.
            actionKey=new KeyMapping("key.icefield_works.use",KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_H,"key.categories.icefield_works");
            event.register(actionKey);
            Living.receive=(id,value)->{
                if(value==0 && !MOTION.containsKey(id))return;
                Motion s=MOTION.computeIfAbsent(id,key->new Motion());
                s.bits=value;
            };
        }
    }
    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        MOTION.clear();area=null;target=-1;cooldown=0;heldUse=null;
    }
    @SubscribeEvent public static void unloaded(EntityLeaveLevelEvent event) {
        if(!event.getLevel().isClientSide() || !(event.getEntity() instanceof PickupTruckEntity e))return;
        MOTION.remove(e.getUUID());
        if(area!=null && area.entity()==e){area=null;target=-1;}
    }
    private static void refresh(Minecraft mc) {
        var p=mc.player;
        if(p==null || mc.getCameraEntity()!=p || mc.screen!=null || p.isSleeping() || p.isPassenger() || p.isSpectator()){
            target=-1;area=null;return;
        }
        if(!Cabin.inside(p,area))area=Cabin.nearby(p);
        target=area==null?-1:Furniture.pick(p,area,mask(area.id()));
    }
    private static void act(Minecraft mc) {
        if(cooldown!=0 || area==null || target<0 || mc.player==null)return;
        Living.request(area.id(),target,target<Furniture.DRAWERS && mc.player.isShiftKeyDown());
        cooldown=6;
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if(cooldown>0)cooldown--;
        if(heldUse!=null && !heldUse.isDown())heldUse=null;
        if(mc.level==null){MOTION.clear();area=null;target=-1;return;}
        MOTION.values().removeIf(Motion::advance);
        refresh(mc);
        if(actionKey!=null)while(actionKey.consumeClick())act(mc);
    }

    // Respect Vettura's HIGHEST camera handler, then precede its normal vehicle/key actions.
    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        if(!event.isUseItem() || event.getHand()!=InteractionHand.MAIN_HAND)return;
        var mc=Minecraft.getInstance();
        if(mc.player==null || !mc.player.getMainHandItem().isEmpty())return;
        refresh(mc);
        if(target<0)return;
        event.setSwingHand(false);event.setCanceled(true);
        if(heldUse==null)act(mc);
        heldUse=event.getKeyMapping();
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void hint(RenderGuiLayerEvent.Post event) {
        if(!VanillaGuiLayers.CROSSHAIR.equals(event.getName()))return;
        var mc=Minecraft.getInstance();
        if(target<0 || area==null || actionKey==null || mc.player==null || mc.screen!=null || mc.options.hideGui)return;
        boolean open=target<Furniture.DRAWERS && (mask(area.id())&(1<<target))!=0;
        NativeHint.draw(event.getGuiGraphics(),mc,target,Cabin.parked(area),open,actionKey);
    }
    private static float[][][] geometry(){
        float[][][] parts=new float[Furniture.DRAWERS][][];
        loadParts(parts,"drawers.bin",0,Furniture.DRAWERS);
        return parts;
    }
    private static void loadParts(float[][][] parts,String resource,int start,int end) {
        try(var stream=CabinClient.class.getResourceAsStream("/assets/icefield_works/"+resource)){
            if(stream==null)throw new IOException("Missing "+resource);
            var in=new DataInputStream(stream);
            for(int i=start;i<end;i++){
                int count=in.readInt();
                if(count<1||count>2048)
                    throw new IOException("Unexpected face count for "+i);
                parts[i]=new float[count][23];
                for(float[] q:parts[i])for(int k=0;k<q.length;k++)q[k]=in.readFloat();
            }
            if(in.read()!=-1)throw new IOException("Unexpected trailing data in "+resource);
        }catch(IOException ex){throw new IllegalStateException("Icefield drawer geometry",ex);}
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || MOTION.isEmpty())return;
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null)return;
        var view=event.getCamera().getPosition();
        var buffers=mc.renderBuffers().bufferSource();
        var pose=event.getPoseStack().last();
        for(var entry:MOTION.entrySet()){
            var rv=Cabin.find(mc.player,entry.getKey());
            if(rv==null)continue;
            var truck=(PickupTruckEntity)rv.entity();
            float f=event.getPartialTick().getGameTimeDeltaPartialTick(false);
            Vec3 o=truck.framePoint(0,0,0,f);
            Vec3 x=truck.framePoint(0,1,0,f).subtract(o);
            Vec3 y=truck.framePoint(0,0,1,f).subtract(o);
            Vec3 z=truck.framePoint(-1,0,0,f).subtract(o);
            Matrix3f basis=new Matrix3f((float)x.x,(float)x.y,(float)x.z,
                (float)y.x,(float)y.y,(float)y.z,(float)z.x,(float)z.y,(float)z.z);
            Matrix4f position=new Matrix4f(pose.pose()).translate((float)(o.x-view.x),
                (float)(o.y-view.y),(float)(o.z-view.z)).mul(new Matrix4f(basis));
            Matrix3f normal=new Matrix3f(pose.normal()).mul(basis);
            int light=LevelRenderer.getLightColor(mc.level,truck.blockPosition().above());
            var layer=RenderType.entityCutoutNoCull(CAB);
            drawSet(buffers.getBuffer(layer),entry.getValue(),f,position,normal,light,GEOMETRY);
            buffers.endBatch(layer);
        }
    }

    private static void drawSet(VertexConsumer v, Motion m, float f, Matrix4f position, Matrix3f normal, int light, float[][][] parts) {
        Vector3f n=new Vector3f();
        for(int i=0;i<parts.length;i++){
            float t=m.last[i]+(m.position[i]-m.last[i])*f;
            if(t<=.001f)continue;
            float delta=(float)Furniture.SLIDE*t*t*(3-2*t);
            float[][] drawer=parts[i];
            for(int j=0;j<drawer.length;j++) {
                float[] q=drawer[j];
                float dx=i<6?delta:-delta;
                normal.transform(q[0],q[1],q[2],n).normalize();
                for(int k=3;k<23;k+=5) {
                    v.addVertex(position,q[k]+dx,q[k+1],q[k+2]).setColor(255,255,255,255)
                     .setUv(q[k+3],q[k+4]).setOverlay(OverlayTexture.NO_OVERLAY)
                     .setLight(light).setNormal(n.x,n.y,n.z);
                }
            }
        }
    }
}
