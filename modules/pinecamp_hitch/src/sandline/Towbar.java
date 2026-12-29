package sandline;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.HashMap;
import java.util.Map;

/** Height-adjustable drop hitch between the receiver and the caravan's coupling head. */
@EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
public final class Towbar {
    private static final ResourceLocation WHITE=ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private record Pair(int car,long until){}
    private static final Map<Integer,Pair> links=new HashMap<>();
    private static ClientLevel world;
    private static long ticks;
    private static void checkLevel(){
        var current=Minecraft.getInstance().level;
        if(world!=current){links.clear();world=current;}
    }
    /** Rear extent of this articulated combination, or zero for a solo tractor. */
    public static double train(PickupTruckEntity t){
        if(!Postline.cab(t))return 0;
        checkLevel();
        if(world==null||t.level()!=world)return 0;
        var cab=Postline.find(t);
        for(var pair:links.entrySet()){
            if(pair.getValue().car()!=t.getId()||!(world.getEntity(pair.getKey()) instanceof PickupTruckEntity van)
                  ||!Postline.box(van)||!Couplings.compatible(t,van))continue;
            var box=Postline.find(van);
            return cab.fifth()+box.king()+box.length();
        }
        return 0;
    }
    /** Draw the two independently interpolated bodies at one common pin.
     * This changes a render matrix only. Never move an entity, a collision
     * body, a storage volume or the server's physical coordinate. */
    public static Vec3 jointShift(PickupTruckEntity pod,float partial){
        if(world==null||world!=pod.level()||!Postline.box(pod))return Vec3.ZERO;
        var pair=links.get(pod.getId());
        if(pair==null||pair.until()<=ticks||!(world.getEntity(pair.car()) instanceof PickupTruckEntity cab)
                ||!Hitch.sharesPin(cab,pod))return Vec3.ZERO;
        var a=Couplings.socket(cab);var b=Couplings.socket(pod);
        Vec3 pin=cab.framePoint(a.forward(),0,a.up(),partial);
        Vec3 delta=pin.subtract(pod.framePoint(b.forward(),0,b.up(),partial));
        // At 100 km/h a local half-second stall spans 14 m. The tracked cab
        // advances ahead of remote interpolation until the server catches up.
        // Let a mounted driver use a wider rendering window for that interval.
        var user=Minecraft.getInstance().player;
        double limit=user!=null&&user.getVehicle()==cab ? 28.0 : 10.0;
        if(!(delta.horizontalDistanceSqr()<limit*limit&&Math.abs(delta.y)<1.65))return Vec3.ZERO;
        return delta;
    }
    static boolean linked(PickupTruckEntity cab,PickupTruckEntity pod){
        if(world!=cab.level())return false;
        var pair=links.get(pod.getId());
        return pair!=null && pair.car()==cab.getId() && pair.until()>ticks;
    }
    static void receive(Hitch.Link message){
        checkLevel();
        if(message.car()==0)links.remove(message.trailer());
        else links.put(message.trailer(),new Pair(message.car(),ticks+40));
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        checkLevel();
        if(!links.isEmpty()&&!Minecraft.getInstance().isPaused()){
            ticks++;
            links.values().removeIf(p->ticks>=p.until());
        }
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES||links.isEmpty())return;
        checkLevel();
        if(world==null)return;
        float dt=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        var buffers=Minecraft.getInstance().renderBuffers().bufferSource();
        var layer=RenderType.entityCutoutNoCull(WHITE,false);
        var camera=e.getCamera().getPosition();
        VertexConsumer out=null;
        for(var pair:links.entrySet()){
            if(!(world.getEntity(pair.getKey()) instanceof PickupTruckEntity trailer)||
               !(world.getEntity(pair.getValue().car()) instanceof PickupTruckEntity car)||
               !Couplings.caravan(trailer)||!Couplings.compatible(car,trailer))continue;
            var socket=Couplings.socket(car);
            var ring=Couplings.socket(trailer);
            Vec3 a=car.framePoint(socket.forward(),0,socket.up(),dt);
            Vec3 b=trailer.framePoint(ring.forward(),0,ring.up(),dt);
            if(a.distanceToSqr(camera)>96*96||!(a.distanceToSqr(b)<4))continue;
            Vec3 inner=car.framePoint(socket.forward()+.38,0,socket.up(),dt);
            Vec3 axis=inner.subtract(a).normalize();
            Vec3 up=trailer.framePoint(ring.forward(),0,ring.up()+1,dt).subtract(b).normalize();
            if(out==null)out=buffers.getBuffer(layer);
            var bar=new Towbar(out,e.getPoseStack().last(),LevelRenderer.getLightColor(world,BlockPos.containing(a)));
            Vec3 top=b.subtract(camera),mount=a.subtract(camera);
            Vec3 neck=mount.add(axis.scale(.09));
            Vec3 base=top.subtract(up.scale(.061));
            bar.rod(inner.subtract(camera),neck,.064,0x303840);
            bar.rod(neck,base,.048,0x525a61);
            bar.rod(base,top.add(up.scale(.081)),.035,0xb6c0c9);
            bar.rod(top.add(up.scale(.072)),top.add(up.scale(.093)),.048,0xc78533);
        }
        if(out!=null)buffers.endBatch(layer);
    }
    private final VertexConsumer out;
    private final PoseStack.Pose pose;
    private final int light;
    private Towbar(VertexConsumer out,PoseStack.Pose pose,int light){
        this.out=out;this.pose=pose;this.light=light;
    }
    private void rod(Vec3 a,Vec3 b,double radius,int color){
        Vec3 dir=b.subtract(a);
        if(dir.lengthSqr()<1.e-6)return;
        var side=dir.cross(dir.horizontalDistance()<.001?new Vec3(1,0,0):new Vec3(0,1,0)).normalize().scale(radius);
        var up=dir.cross(side).normalize().scale(radius);
        Vec3[] v={side.add(up),up.subtract(side),side.add(up).scale(-1),side.subtract(up)};
        for(int i=0;i<4;i++){
            Vec3 p=v[i],q=v[(i+1)%4];
            face(a.add(p),a.add(q),b.add(q),b.add(p),color);
        }
        face(a.add(v[3]),a.add(v[2]),a.add(v[1]),a.add(v[0]),color);
        face(b.add(v[0]),b.add(v[1]),b.add(v[2]),b.add(v[3]),color);
    }
    private void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color){
        var n=b.subtract(a).cross(d.subtract(a)).normalize();
        vertex(a,n,color,0,0);vertex(b,n,color,1,0);vertex(c,n,color,1,1);vertex(d,n,color,0,1);
    }
    private void vertex(Vec3 p,Vec3 n,int color,float u,float v){
        out.addVertex(pose.pose(),(float)p.x,(float)p.y,(float)p.z).setColor(color>>16,(color>>8)&255,color&255,255)
            .setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
            .setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
    }
}
