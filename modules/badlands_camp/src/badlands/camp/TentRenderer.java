package badlands.camp;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vettura.client.render.ShaderCompat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Moving parts of the Badlands racks, in Vettura's interpolated vehicle frame. */
@EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
public final class TentRenderer {
    private TentRenderer(){}
    private static final ResourceLocation DUNE=ResourceLocation.parse("badlands:dune");
    private static final ResourceLocation EMBER=ResourceLocation.parse("badlands:ember");
    private static final ResourceLocation SAND=texture("dune");
    private static final ResourceLocation RUST=texture("ember");
    private static TentMesh dune,ember;

    private static ResourceLocation texture(String model){
        return ResourceLocation.fromNamespaceAndPath(Camp.ID,"textures/"+model+".png");
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
        var mc=Minecraft.getInstance();
        var level=mc.level;
        if(level==null || mc.player==null)return;
        var view=event.getCamera().getPosition();
        float f=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var buffers=mc.renderBuffers().bufferSource();
        var pose=event.getPoseStack().last();
        for(var entity:level.entitiesForRendering()){
            if(!(entity instanceof PickupTruckEntity truck) || truck.isRemoved() || truck.isInvisible())continue;
            var type=truck.vehicleType();
            if(type==null)continue;
            boolean sand=DUNE.equals(type.id);
            if(!sand && !EMBER.equals(type.id))continue;
            if(!mc.getEntityRenderDispatcher().shouldRender(truck,event.getFrustum(),view.x,view.y,view.z))continue;
            if(sand && dune==null)dune=new TentMesh("dune");
            if(!sand && ember==null)ember=new TentMesh("ember");

            // The frame is forward/right/up, the mesh is right/up/back.
            // Keep doubles until after the camera-relative translation.
            Vec3 o=truck.framePoint(0,0,0,f);
            Vec3 x=truck.framePoint(0,1,0,f).subtract(o);
            Vec3 y=truck.framePoint(0,0,1,f).subtract(o);
            Vec3 z=truck.framePoint(-1,0,0,f).subtract(o);
            var basis=new Matrix3f((float)x.x,(float)x.y,(float)x.z,
                (float)y.x,(float)y.y,(float)y.z,(float)z.x,(float)z.y,(float)z.z);
            var position=new Matrix4f(pose.pose()).translate((float)(o.x-view.x),
                (float)(o.y-view.y),(float)(o.z-view.z)).mul(new Matrix4f(basis));
            var normal=new Matrix3f(pose.normal()).mul(new Matrix3f(basis).normal());
            int light=LevelRenderer.getLightColor(level,BlockPos.containing(o.add(y.scale(3.4))));
            var mesh=sand?dune:ember;
            float deployed=TentClient.deployed(truck,f);
            float[] points=mesh.sample(deployed,TentClient.privacy(truck,f));
            RenderType layer=RenderType.entityCutout(sand?SAND:RUST);
            drawFaces(buffers.getBuffer(layer),mesh,points,position,normal,light,deployed>.8f && !ShaderCompat.activeShadowPass());
            buffers.endBatch(layer);
        }
    }

    static void drawFaces(VertexConsumer v,TentMesh mesh,float[] p,Matrix4f position,
                                  Matrix3f normal,int light,boolean lampOn){
        var n=new Vector3f();
        var q=mesh.corners;
        for(int i=0;i<q.length;i+=4){
            int a=3*q[i],b=3*q[i+1],c=3*q[i+2];
            float ux=p[b]-p[a],uy=p[b+1]-p[a+1],uz=p[b+2]-p[a+2];
            float vx=p[c]-p[a],vy=p[c+1]-p[a+1],vz=p[c+2]-p[a+2];
            normal.transform(uy*vz-uz*vy,uz*vx-ux*vz,ux*vy-uy*vx,n);
            if(n.lengthSquared()<1e-22f)continue;
            n.normalize();
            int lit=mesh.lamps[i>>2]!=0 && lampOn?LightTexture.FULL_BRIGHT:light;
            for(int k=i;k<i+4;k++){
                int j=q[k],offset=3*j;
                v.addVertex(position,p[offset],p[offset+1],p[offset+2]).setColor(255,255,255,255)
                    .setUv(mesh.uv[j*2],mesh.uv[j*2+1]).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(lit).setNormal(n.x,n.y,n.z);
            }
        }
    }
}
