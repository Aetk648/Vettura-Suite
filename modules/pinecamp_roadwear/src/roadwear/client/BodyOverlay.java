package roadwear.client;

import com.antaurora.vettura.client.render.ShaderCompat;
import com.antaurora.vettura.client.vehicle.PickupTruckRenderer;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vextris.mesh.MeshBone;
import com.antaurora.vextris.mesh.MeshLayer;
import com.antaurora.vextris.mesh.MeshModel;
import com.antaurora.vextris.mesh.MeshPart;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3f;
import roadwear.Roadwear;
import roadwear.Surface;

import java.util.ArrayList;
import java.util.List;

/**
 * Reuses only the outer cutout pass. Store bone poses before the vehicle renderer
 * pops them, and replay the visible plates after the opaque GPU batch has closed.
 * Native lighting, animated doors, part loss and crush geometry remain authoritative.
 */
public final class BodyOverlay {
    private BodyOverlay(){}
    private record Bone(MeshModel mesh,String name,PoseStack.Pose pose){}
    private static final List<MeshModel> sources=new ArrayList<>(2);
    private static final List<Bone> draw=new ArrayList<>();
    private static MeshModel current;
    private static boolean capture;
    private static float[] finish;
    private static float distance;
    public static float distance(Entity e) {
        return (float)e.position().distanceTo(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
    }
    public static void start(PickupTruckEntity t,float f){
        reset();
        if(PickupTruckRenderer.preview || t.isInvisible() || t.isRemoved() || t.vehicleType()==null)return;
        var state=Finishes.read(t,f,Roadwear.debris(t));
        if(state==null || ShaderCompat.activeShadowPass())return;
        distance=distance(t);
        if(distance>=84)return;
        finish=state;
        capture=true;
    }
    public static void model(MeshModel m){if(capture)current=m;else WheelMarks.model(m);}
    public static void pose(PoseStack stack,MeshBone bone) {
        if(!capture){WheelMarks.pose(stack,bone);return;}
        if(current==null)return;
        var origin=current.origin();
        if(!sources.contains(origin))sources.add(origin);
        draw.add(new Bone(current,bone.name(),stack.last().copy()));
    }
    public static void stop(){capture=false;current=null;}
    public static void wheels(){stop();WheelMarks.start(finish,distance);}
    public static void reset(){stop();WheelMarks.reset();sources.clear();draw.clear();finish=null;}
    public static Surface.Body dimensions(PickupTruckEntity e){
        float front=-.15f,back=.15f,top=.4f,half=.32f;
        for(var b:e.layout().body){
            front=Math.min(front,(float)-b.f1());back=Math.max(back,(float)-b.f0());
            half=Math.max(half,(float)Math.max(Math.abs(b.r0()),Math.abs(b.r1())));
            top=Math.max(top,(float)b.y1());
        }
        var spec=e.spec();
        float radius=(float)Math.clamp(spec.radius,.16,2.5);
        float sill=(float)Math.clamp(e.layout().cabFloor*.92,.20,1.68*radius);
        float[] axles=new float[spec.axles.length];
        for(int i=0;i<axles.length;i++)axles[i]=(float)spec.axles[i].z;
        return new Surface.Body(front,back,half,top,sill,radius,axles,false);
    }
    /** Pivot is applied once for projection and supplied by the captured matrix for drawing. */
    record Section(MeshPart p, MeshBone pivot) implements Surface.Part {
        public Object key(){return p.origin();}
        public String name(){return p.name();}
        public int faces(){return p.faceCount();}
        public int size(int f){return p.faceSize(f);}
        public float xyz(int f,int i,int a){
            float v=p.value(p.faceStart(f)+i,a);
            if(pivot==null)return v;
            return v+switch(a){case 0->pivot.pivotX();case 1->pivot.pivotY();default->pivot.pivotZ();};
        }
        public float normal(int f,int a){return p.faceNormal(f,a);}
    }
    public static Surface build(Surface.Body b,List<MeshModel> models){
        var parts=new ArrayList<Surface.Part>();
        for(var model:models)for(var bone:model.roots()){
            if(bone.neverRender())continue;
            for(var p:model.parts(bone.name(),MeshLayer.CUTOUT))parts.add(new Section(p,bone));
        }
        return new Surface(b,parts);
    }
    private static List<String> hidden(PickupTruckEntity e){
        for(var p:e.vehicleType().paints)
            if(!p.hide().isEmpty() && p.main()==e.paint() && p.second()==e.secondPaint())return p.hide();
        return List.of();
    }
    public static void flush(PickupTruckEntity e,MultiBufferSource buffers,int light){
        if(finish==null || sources.isEmpty()){reset();return;}
        try {
            var key=List.copyOf(sources);
            var body=dimensions(e);
            var sheet=Finishes.get(e,key,()->build(body,key),finish,distance);
            if(sheet==null)return;
            var excluded=hidden(e);
            var pen=new Pen(sheet,buffers,light,distance);
            for(var bone:draw){
                partLoop:for(var part:bone.mesh.parts(bone.name,MeshLayer.CUTOUT)){
                    if(!sheet.shape.faces().containsKey(part.origin()) || !e.damage().drawn(part.name()))continue;
                    for(var prefix:excluded)if(part.name().startsWith(prefix))continue partLoop;
                    pen.apply(new Section(part,null),bone.pose);
                }
            }
            WheelMarks.draw(pen,distance);
            Attachments.submit(e,sheet,finish);
        }finally{reset();}
    }
    static final class Pen {
        final Finishes.Sheet sheet;
        final VertexConsumer out;
        final int light;
        final float offset,alpha;
        final Vector3f normal=new Vector3f();
        Pen(Finishes.Sheet sheet,MultiBufferSource buffers,int light,float distance){
            this.sheet=sheet;this.light=light;
            offset=Math.clamp(.00155f+distance*.000061f,.00155f,.006f);
            alpha=Math.clamp((84-distance)/18f,0,1);
            out=buffers.getBuffer(RenderType.entityTranslucent(sheet.name,false));
        }
        void apply(Surface.Part p,PoseStack.Pose pose){
            float[] uv=sheet.shape.faces().get(p.key());
            if(uv==null)return;
            apply(p,pose,uv,1,0,0,1,sheet.shape.height()/(float)sheet.tread.height);
        }
        void apply(Surface.Part p,PoseStack.Pose pose,float[] uv,float fade,
                   int x,int y,float sx,float sy){
            for(int i=0;i<uv.length;i+=Surface.STRIDE){
                int f=(int)uv[i];
                int n=p.size(f);
                float nx=p.normal(f,0),ny=p.normal(f,1),nz=p.normal(f,2);
                if(nx*nx+ny*ny+nz*nz<.0001f)continue;
                pose.normal().transform(normal.set(nx,ny,nz)).normalize();
                int a=Math.round(255*uv[i+1]*alpha*fade);
                for(int j=0;j<4;j++){
                    int q=Math.min(j,n-1);
                    out.addVertex(pose.pose(),p.xyz(f,q,0)+nx*offset,p.xyz(f,q,1)+ny*offset,p.xyz(f,q,2)+nz*offset)
                       .setColor(255,255,255,a).setUv((x+uv[i+2+j*2])*sx,(y+uv[i+3+j*2])*sy)
                       .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                       .setNormal(normal.x,normal.y,normal.z);
                }
            }
        }
    }
}
