package roadwear.client;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vettura.client.render.ShaderCompat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import roadwear.Roadwear;
import roadwear.Treads;
import roadwear.Weathering;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/**
 * Icefield adds the Panther's moving track shoes after the normal wheels.
 * Use its installed path table and pitch to follow each side without changing
 * its renderer. The original rollers still use their individual tyre masks.
 */
@EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
public final class Attachments {
    private Attachments(){}
    private static final Map<PickupTruckEntity,Finishes.Sheet> queue=new WeakHashMap<>();
    private static final Map<String,Optional<Belt>> tables=new HashMap<>();
    static void submit(PickupTruckEntity e,Finishes.Sheet s,float[] finish){
        if(s.cover!=null && s.distance<74){
            for(int i=0;i<4;i++)if(finish[Weathering.CAP+i]>0){queue.put(e,s);break;}
            return;
        }
        if(s.drawnWheels==0 || s.distance>=46 || e.spec().wheels!=10)return;
        var id=e.vehicleType().id;
        if(id.getNamespace().equals("icefield") && (id.getPath().equals("panther") || id.getPath().equals("panthercargo")))
            queue.put(e,s);
    }
    private record Belt(int links,int steps,int teeth,float[] path,float[][] shoes){
        static Optional<Belt> load(String type){
            var file=ModList.get().getModFileById(suite.VetturaSuite.ID);
            if(file==null)return Optional.empty();
            var path=file.getFile().findResource("assets","icefield_works",type+"_treads.bin");
            try(var in=new DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(path)))){
                int links=in.readInt(),steps=in.readInt(),teeth=in.readInt(),faces=in.readInt();
                if(links<16 || links>256 || steps!=64 || teeth<1 || teeth>512 || faces<5 || faces>128)
                    return Optional.empty();
                var course=new float[links*steps*4];
                var shoes=new float[faces][23];
                for(int j=0;j<course.length;j++)course[j]=in.readFloat();
                for(var q:shoes)for(int i=0;i<q.length;i++)q[i]=in.readFloat();
                if(in.read()!=-1)return Optional.empty();
                return Optional.of(new Belt(links,steps,teeth,course,shoes));
            }catch(IOException ex){
                return Optional.empty();
            }
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void draw(RenderLevelStageEvent ev){
        if(queue.isEmpty() || ev.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
        try{
            var mc=Minecraft.getInstance();
            if(mc.level==null || mc.player==null || ShaderCompat.activeShadowPass())return;
            float t=ev.getPartialTick().getGameTimeDeltaPartialTick(false);
            var view=ev.getCamera().getPosition();
            var pose=ev.getPoseStack().last();
            var buffers=mc.renderBuffers().bufferSource();
            for(var entry:queue.entrySet()){
                var e=entry.getKey();var sheet=entry.getValue();
                if(e.isRemoved() || e.level()!=mc.level || e.isInvisible() || e.vehicleType()==null ||
                        !Finishes.resident(e,sheet))continue;
                var belt=sheet.cover==null?tables.computeIfAbsent(e.vehicleType().id.getPath(),Belt::load).orElse(null):null;
                if(sheet.cover==null && (belt==null || sheet.drawnWheels==0))continue;
                var o=e.framePoint(0,0,0,t);
                var r=e.framePoint(0,1,0,t).subtract(o);
                var u=e.framePoint(0,0,1,t).subtract(o);
                var b=e.framePoint(-1,0,0,t).subtract(o);
                var base=new Matrix3f((float)r.x,(float)r.y,(float)r.z,(float)u.x,(float)u.y,(float)u.z,
                                      (float)b.x,(float)b.y,(float)b.z);
                var pos=new Matrix4f(pose.pose()).translate((float)(o.x-view.x),(float)(o.y-view.y),(float)(o.z-view.z))
                                                .mul(new Matrix4f(base));
                var norm=new Matrix3f(pose.normal()).mul(base);
                var layer=RenderType.entityTranslucent(sheet.name,false);
                var out=buffers.getBuffer(layer);
                int light=LevelRenderer.getLightColor(mc.level,e.blockPosition().above());
                if(sheet.cover!=null){
                    sheet.cover.draw(e,t,out,pos,norm,light,sheet.distance);
                    buffers.endBatch(layer);
                    continue;
                }
                for(int side=4;side<=5;side++){
                    int station=side;
                    if((sheet.drawnWheels&(1<<side))==0){
                        for(station=side%2;station<10;station+=2)if((sheet.drawnWheels&(1<<station))!=0)break;
                        if(station>=10)continue;
                    }
                    run(out,belt,pos,norm,light,(float)e.spec().hubX[side],e.wheelSpin(side,t),sheet,station);
                }
                buffers.endBatch(layer);
            }
        }finally{queue.clear();}
    }

    private static void run(VertexConsumer out,Belt belt,Matrix4f pos,Matrix3f norm,int light,
                            float x,float rotation,Finishes.Sheet sheet,int wheel){
        if(!Float.isFinite(rotation) || wheel>=sheet.tread.count)return;
        Treads tex=sheet.tread;
        double pitch=rotation*belt.teeth/(Math.PI*2);
        double frame=(pitch-Math.floor(pitch))*belt.steps;
        int step=(int)frame;
        if(step>=belt.steps)step=0;
        float k=(float)(frame-Math.floor(frame));
        int faces=sheet.distance>32?5:belt.shoes.length;
        int alpha=Math.round(236*Math.clamp((46-sheet.distance)/15f,0,1));
        float offset=.0016f+sheet.distance*.000064f;
        var n=new Vector3f();
        float v0=tex.y(wheel)+61;
        for(int i=0;i<belt.links;i++){
            int at=(i*belt.steps+step)*4;
            int next=(at+4)%belt.path.length;
            float y=mix(belt.path,at,next,k),z=mix(belt.path,at+1,next+1,k);
            float ny=mix(belt.path,at+2,next+2,k),nz=mix(belt.path,at+3,next+3,k);
            int link=Math.floorMod(i-(int)Math.floor(pitch),belt.links);
            float u0=tex.x(wheel)+7+(link%7)*6;
            for(int f=0;f<faces;f++){
                var q=belt.shoes[f];
                if(q[1]<-.5f)continue;
                norm.transform(q[0],q[1]*ny+q[2]*nz,q[1]*nz-q[2]*ny,n).normalize();
                for(int p=3;p<23;p+=5){
                    float across=q[p]+q[0]*offset,h=q[p+1]+q[1]*offset,t=q[p+2]+q[2]*offset;
                    out.addVertex(pos,x+across,y+ny*h+nz*t,z+nz*h-ny*t)
                            .setColor(255,255,255,alpha).setUv((u0+q[p+2]*36)/tex.stride,(v0+q[p]*18)/tex.height)
                            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n.x,n.y,n.z);
                }
            }
        }
        sheet.tracked=true;
    }
    private static float mix(float[] v,int a,int b,float t){return v[a]+(v[b]-v[a])*t;}
}
