package roadwear.client;

import com.antaurora.vextris.client.MeshGpuCache;
import com.antaurora.vextris.mesh.MeshBone;
import com.antaurora.vextris.mesh.MeshLayer;
import com.antaurora.vextris.mesh.MeshModel;
import com.antaurora.vextris.mesh.MeshPart;
import com.mojang.blaze3d.vertex.PoseStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import roadwear.Surface;
import roadwear.Treads;
import roadwear.Weathering;

/**
 * Capture actual tyre faces after suspension, steering, dual-wheel offsets,
 * spin and flat-tyre transforms. Neither the spare nor lost wheels reach draw.
 * All state belongs to the render thread. UV cache values do not retain meshes.
 */
public final class WheelMarks {
    private WheelMarks(){}
    private static final Map<MeshPart,float[]> uv=new WeakHashMap<>();
    private record Rubber(MeshPart part,int wheel,PoseStack.Pose pose){}
    private static final List<Rubber> patches=new ArrayList<>();
    private static int index=-1;
    private static MeshModel current;
    private static float[] sample;

    static void start(float[] values,float distance){
        reset();
        if(distance<46 && values!=null && values.length==Weathering.SIZE)sample=values;
    }
    public static void end(){index=-1;current=null;sample=null;}
    static void reset(){end();patches.clear();}
    public static void select(int wheel){
        current=null;index=-1;
        if(sample!=null && wheel>=0 && wheel<Weathering.MAX_WHEELS &&
                (sample[Weathering.RUBBER_MUD+wheel]>0 || sample[Weathering.RUBBER_SNOW+wheel]>0))index=wheel;
    }
    static void model(MeshModel m){if(index>=0)current=m;}
    static void pose(PoseStack stack,MeshBone bone){
        if(index>=0 && current!=null)capture(current,bone,null,stack);
    }
    private static boolean rubber(String name){
        String n=name.toLowerCase(Locale.ROOT);
        return !n.contains("spare") &&
                (n.contains("tire") || n.contains("tyre") || n.contains("roller") || n.contains("tread"));
    }
    public static void capture(MeshModel m,MeshBone bone,MeshGpuCache.PartSelector selector,PoseStack stack){
        if(index<0 || m==null || bone.neverRender())return;
        parts:for(var part:m.parts(bone.name(),MeshLayer.CUTOUT)){
            if(!rubber(part.name()) || selector!=null && !selector.accepts(part))continue;
            // The fast path can visit a bone both in hinge() and in cachedOrCpu().
            for(int j=patches.size()-1;j>=0;j--){
                var recent=patches.get(j);
                if(recent.wheel!=index)break;
                if(recent.part==part && recent.pose.pose().equals(stack.last().pose()))continue parts;
            }
            patches.add(new Rubber(part,index,stack.last().copy()));
        }
    }
    /** Project sidewalls in the wheel plane. Unroll the tread around the axle,
     * crossing the angular seam via the strip's periodic padding. */
    static float[] project(MeshPart p){
        float radius=0,half=0;
        for(int k=0;k<p.cornerCount();k++){
            float y=p.value(k,1),z=p.value(k,2);
            radius=Math.max(radius,y*y+z*z);
            half=Math.max(half,Math.abs(p.value(k,0)));
        }
        radius=(float)Math.sqrt(radius);
        if(radius<.02f || half<.002f)return new float[0];
        float[] target=new float[p.faceCount()*Surface.STRIDE];
        int at=0;
        for(int f=0;f<p.faceCount();f++){
            int n=p.faceSize(f);
            if(n<3 || n>4)continue;
            int k=p.faceStart(f);
            float nx=p.faceNormal(f,0),ny=p.faceNormal(f,1),nz=p.faceNormal(f,2);
            float ay=0,az=0;
            for(int i=k;i<k+n;i++){ay+=p.value(i,1);az+=p.value(i,2);}
            ay/=n;az/=n;
            float radial=(float)Math.sqrt(ay*ay+az*az)/radius;
            float facing=(ny*ay+nz*az)/radius;
            if(radial<.36f || facing<-.24f || nx*nx+ny*ny+nz*nz<.01f)continue;
            boolean side=Math.abs(nx)>.57f || radial<.81f;
            if(!side && facing<.05f && radial<.91f)continue;
            target[at++]=f;
            target[at++]=Math.clamp(.47f+.64f*radial-.21f*Math.abs(nx),.44f,1);
            float initial=0;
            for(int i=0;i<4;i++){
                int j=k+Math.min(i,n-1);
                float y=p.value(j,1),z=p.value(j,2);
                if(side){
                    target[at++]=26+24*z/radius;
                    target[at++]=26+24*y/radius;
                }else{
                    float angle=(float)(Math.atan2(z,y)/(2*Math.PI)+.5);
                    if(i==0)initial=angle;
                    else angle-=Math.round(angle-initial);
                    target[at++]=Math.clamp(4+Treads.PERIOD*angle,.5f,Treads.W-.5f);
                    target[at++]=61+8*p.value(j,0)/half;
                }
            }
        }
        return Arrays.copyOf(target,at);
    }

    static void draw(BodyOverlay.Pen pen,float distance){
        var tread=pen.sheet.tread;
        int bits=0;
        float fade=Math.clamp((46-distance)/15f,0,1);
        pen.sheet.drawnWheels=0;
        if(fade==0)return;
        for(var p:patches){
            if(p.wheel>=tread.count)continue;
            float[] faces=uv.computeIfAbsent(p.part.origin(),WheelMarks::project);
            if(faces.length==0)continue;
            bits|=1<<p.wheel;
            pen.apply(new BodyOverlay.Section(p.part,null),p.pose,faces,fade,
                    tread.x(p.wheel),tread.y(p.wheel),1f/tread.stride,1f/tread.height);
        }
        pen.sheet.drawnWheels=bits;
    }
}
