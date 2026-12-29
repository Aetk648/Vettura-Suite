package pinecamp;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.io.DataInputStream;
import java.io.IOException;

/** Adds the articulated shoes to the permanent belts on tracked vehicles.
 * Uses Vettura's interpolated spin angles, including reverse, braking and slip.
 * The two sides are sampled separately at the middle road wheels.
 */
@EventBusSubscriber(modid=suite.VetturaSuite.ID, value=Dist.CLIENT)
public final class TrackRenderer {
    private TrackRenderer() {}
    private static final Belt TAIGA = new Belt("polarway:taiga",12,85,16,16,4.1);
    private static final Belt KHARKOV = new Belt("southpole:kharkov2",12,121,18,20,5.5);

    /** Both the animated atlas and the path table belong to one vehicle model. */
    private static final class Belt {
        final ResourceLocation id, texture;
        final int wheels, links, teeth, steps;
        final double extent;
        final float[] path;
        final float[][] shoe;
        Belt(String model,int wheels,int links,int teeth,int faces,double extent) {
            this.id=ResourceLocation.parse(model);
            this.wheels=wheels;
            this.extent=extent;
            this.links=links;
            this.teeth=teeth;
            this.steps=64;
            String base=id.getPath()+"_treads";
            this.texture=ResourceLocation.fromNamespaceAndPath(Living.ID,"textures/"+base+".png");
            try(var stream=TrackRenderer.class.getResourceAsStream("/assets/"+Living.ID+"/"+base+".bin")){
                if(stream==null)throw new IOException("Missing track data");
                var data=new DataInputStream(stream);
                if(data.readInt()!=links || data.readInt()!=steps || data.readInt()!=teeth || data.readInt()!=faces)
                    throw new IOException("Incorrect track data");
                path=new float[links*steps*4];
                for(int i=0;i<path.length;i++)path[i]=data.readFloat();
                shoe=new float[faces][23];
                for(float[] quad:shoe)for(int i=0;i<quad.length;i++)quad[i]=data.readFloat();
                if(data.read()!=-1)throw new IOException("Unexpected trailing track data");
            } catch(IOException ex) {
                throw new IllegalStateException("Tread geometry for "+model,ex);
            }
        }
    }

    // Vettura 1.2.9 provides at most six physical axles. The other two
    // stations use the very same roller mesh and atlas swatches as those six.
    private static final float[][] ROLLER;
    private static final float RADIUS;
    static {
        try(var stream=TrackRenderer.class.getResourceAsStream("/assets/"+Living.ID+"/kharkov2_rollers.bin")){
            if(stream==null)throw new IOException("Missing roller data");
            var data=new DataInputStream(stream);
            int quads=data.readInt();
            RADIUS=data.readFloat();
            if(quads<=0 || quads>4096 || !(RADIUS>.4f && RADIUS<.55f))
                throw new IOException("Incorrect roller data");
            ROLLER=new float[quads][23];
            for(float[] q:ROLLER)for(int i=0;i<q.length;i++)q[i]=data.readFloat();
            if(data.read()!=-1)throw new IOException("Unexpected trailing roller data");
        }catch(IOException e){
            throw new IllegalStateException("Kharkov road wheels",e);
        }
    }
    private static void rollers(VertexConsumer v,Matrix4f pos,Matrix3f normal,int light,float centre,float angle) {
        float side=centre<0?-1:1;
        if(!Float.isFinite(angle))angle=0;
        float c=(float)Math.cos(angle),s=(float)Math.sin(angle);
        Vector3f n=new Vector3f();
        for(float[] q:ROLLER){
            // Mirror the opposite wheel around Y before applying the same -X
            // rotation that the vehicle renderer uses for positive wheelSpin.
            normal.transform(side*q[0],c*q[1]+s*side*q[2],c*side*q[2]-s*q[1],n).normalize();
            for(int k=-1;k<=1;k+=2){
                for(int i=3;i<23;i+=5){
                    float y=q[i+1],z=side*q[i+2];
                    v.addVertex(pos,centre+side*q[i],RADIUS+c*y+s*z,k*1.5f+c*z-s*y)
                        .setColor(255,255,255,255).setUv(q[i+3],q[i+4])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n.x,n.y,n.z);
                }
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null)return;
        var camera=event.getCamera().getPosition();
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var pose=event.getPoseStack().last();
        var buffers=mc.renderBuffers().bufferSource();
        RenderType layer=null;
        VertexConsumer v=null;
        Belt active=null;
        for(var entity:mc.level.entitiesForRendering()){
            if(!(entity instanceof PickupTruckEntity truck) || truck.isRemoved() || truck.isInvisible())continue;
            var type=truck.vehicleType();
            if(type==null)continue;
            Belt belt=TAIGA.id.equals(type.id)?TAIGA:KHARKOV.id.equals(type.id)?KHARKOV:null;
            if(belt==null || truck.spec().wheels!=belt.wheels)continue;
            double dist=camera.distanceToSqr(truck.position());
            if((belt==TAIGA && dist>64*64) || !event.getFrustum().isVisible(truck.getBoundingBox().inflate(belt.extent)))continue;
            Vec3 o=truck.framePoint(0,0,0,partial);
            Vec3 x=truck.framePoint(0,1,0,partial).subtract(o);
            Vec3 y=truck.framePoint(0,0,1,partial).subtract(o);
            Vec3 z=truck.framePoint(-1,0,0,partial).subtract(o);
            Matrix3f axes=new Matrix3f((float)x.x,(float)x.y,(float)x.z,
                (float)y.x,(float)y.y,(float)y.z,(float)z.x,(float)z.y,(float)z.z);
            Matrix4f pos=new Matrix4f(pose.pose()).translate((float)(o.x-camera.x),
                (float)(o.y-camera.y),(float)(o.z-camera.z)).mul(new Matrix4f(axes));
            Matrix3f normal=new Matrix3f(pose.normal()).mul(axes);
            int light=LevelRenderer.getLightColor(mc.level,truck.blockPosition().above());
            if(active!=belt){
                if(layer!=null)buffers.endBatch(layer);
                active=belt;
                layer=RenderType.entityCutoutNoCull(belt.texture);
                v=buffers.getBuffer(layer);
            }
            // The middle axle is not steered. Vettura orders hubs by axle and side.
            int hub=belt.wheels/2-2;
            for(int idx=hub;idx<hub+2;idx++){
                float centre=(float)truck.spec().hubX[idx];
                float angle=truck.wheelSpin(idx,partial);
                if(belt==KHARKOV)rollers(v,pos,normal,light,centre,angle);
                if(dist<=64*64)drawBelt(belt,v,pos,normal,light,centre,angle,dist>32*32);
            }
        }
        if(layer!=null)buffers.endBatch(layer);
    }

    // A full wheel revolution advances an integral number of pitches. Keeping just the
    // sub-pitch phase allows the spin to wrap at 2*pi without a visible jump.
    private static void drawBelt(Belt belt,VertexConsumer v,Matrix4f pos,Matrix3f normal,int light,
                                 float centre,float angle,boolean distant) {
        double pitch=Float.isFinite(angle)?angle*(belt.teeth/(2*Math.PI)):0;
        double frame=(pitch-Math.floor(pitch))*belt.steps;
        int step=(int)frame;
        if(step==belt.steps){step=0;frame=0;}
        float alpha=(float)(frame-step);
        int count=distant?5:belt.shoe.length;
        Vector3f n=new Vector3f();
        for(int link=0;link<belt.links;link++){
            int k=(link*belt.steps+step)*4;
            int next=k+4==belt.path.length?0:k+4;
            float y=belt.path[k]+alpha*(belt.path[next]-belt.path[k]);
            float z=belt.path[k+1]+alpha*(belt.path[next+1]-belt.path[k+1]);
            float ny=belt.path[k+2]+alpha*(belt.path[next+2]-belt.path[k+2]);
            float nz=belt.path[k+3]+alpha*(belt.path[next+3]-belt.path[k+3]);
            for(int face=0;face<count;face++){
                float[] q=belt.shoe[face];
                normal.transform(q[0],q[1]*ny+q[2]*nz,q[1]*nz-q[2]*ny,n).normalize();
                for(int i=3;i<23;i+=5){
                    float h=q[i+1],t=q[i+2];
                    v.addVertex(pos,centre+q[i],y+ny*h+nz*t,z+nz*h-ny*t)
                        .setColor(255,255,255,255).setUv(q[i+3],q[i+4])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n.x,n.y,n.z);
                }
            }
        }
    }
}
