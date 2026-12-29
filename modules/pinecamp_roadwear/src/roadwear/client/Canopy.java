package roadwear.client;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import roadwear.Surface;
import roadwear.Weathering;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Optional falling snow on the two folding roofs. Read the installed tent's
 * own keyframes, keeping just the upward roof cloth/bedroll faces. The drapes,
 * straps, lamps and bunks never sample the snow. No edits to camping state.
 */
final class Canopy {
    static int kind(Entity e){
        if(!(e instanceof PickupTruckEntity t) || t.vehicleType()==null)return 0;
        var key=t.vehicleType().id;
        if(!key.getNamespace().equals("badlands") || !suite.VetturaSuite.includes("badlands_camp"))return 0;
        return switch(key.getPath()){case "dune"->1;case "ember"->2;default->0;};
    }
    private static final Map<Integer,Optional<float[][]>> roofs=new ConcurrentHashMap<>();
    private static Optional<float[][]> load(int kind){
        var file=ModList.get().getModFileById(suite.VetturaSuite.ID);
        if(file==null)return Optional.empty();
        var raw=file.getFile().findResource("assets","badlands_camp",kind==1?"dune.bin":"ember.bin");
        try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(raw)))){
            if(in.readInt()!=0x42435431 || in.readInt()!=6)return Optional.empty();
            int count=in.readInt(),faces=in.readInt();
            if(count<=0 || count>65536 || faces<=0 || faces>32768)return Optional.empty();
            in.skipNBytes(8L*count);
            int[] corners=new int[faces*4];
            for(int i=0;i<corners.length;i++){
                int n=in.readInt();
                if(n<0 || n>=count)return Optional.empty();
                corners[i]=n*3;
            }
            byte[] lamps=new byte[faces];in.readFully(lamps);
            float[][] poses=new float[13][3*count];
            for(var frame:poses)for(int k=0;k<frame.length;k++)frame[k]=in.readFloat();
            if(in.read()!=-1)return Optional.empty();
            // Select once in the fully deployed pose. Re-use those same vertices
            // while folding so snow does not jump to adjacent pieces of fabric.
            float[] p=poses[6];int end=0;
            var n=new Vector3f();
            for(int k=0;k<corners.length;k+=4){
                int a=corners[k],b=corners[k+1],c=corners[k+2],d=corners[k+3];
                if(lamps[k/4]!=0 || (p[a+1]+p[b+1]+p[c+1]+p[d+1])*.25f<4.01f)continue;
                normal(p,a,b,c,n);
                if(n.y<.00055f || n.y*n.y<.33f*n.lengthSquared())continue;
                System.arraycopy(corners,k,corners,end,4);
                end+=4;
            }
            if(end==0)return Optional.empty();
            float[][] selected=new float[13][end*3];
            for(int i=0;i<13;i++)for(int j=0;j<end;j++)System.arraycopy(poses[i],corners[j],selected[i],j*3,3);
            return Optional.of(selected);
        }catch(IOException ex){return Optional.empty();}
    }
    private static void normal(float[] v,int a,int b,int c,Vector3f n){
        n.set(v[b]-v[a],v[b+1]-v[a+1],v[b+2]-v[a+2]);
        n.cross(v[c]-v[a],v[c+1]-v[a+1],v[c+2]-v[a+2]);
    }
    private final float[][] poses;
    private final float[] points,uv;
    private final int x0,y0,span,stride;
    private final int[] color;
    private final byte[] threshold;
    private final float middle;
    static Canopy make(int kind,Surface map,int height,UUID id){
        if(kind==0)return null;
        var roof=roofs.computeIfAbsent(kind,Canopy::load).orElse(null);
        return roof==null?null:new Canopy(kind,roof,map,height,id);
    }
    private Canopy(int kind,float[][] frames,Surface map,int height,UUID id){
        poses=frames;
        middle=kind==1?-.114f:.937f;
        points=new float[poses[0].length];uv=new float[points.length/3*2];
        // The spare square to the right of the top projection is unused on
        // every body atlas. No second texture, binding or GPU allocation.
        x0=map.len;y0=map.high*2;span=map.wide;stride=map.width;
        for(int j=0,k=0;j<points.length;j+=3){
            uv[k++]=(x0+2+clamp(.5f+poses[6][j]/3.02f)*(span-4))/stride;
            uv[k++]=(y0+2+clamp(.5f+(poses[6][j+2]-middle)/3.38f)*(span-4))/height;
        }
        color=new int[span*span];threshold=new byte[color.length];
        int seed=id.hashCode();
        for(int j=0,k=0;j<span;j++)for(int i=0;i<span;i++,k++){
            float grain=rnd(i,j,seed),mid=rnd(i/3,j/3,seed+9),cloud=rnd(i/9,j/7,seed+20);
            float f=.46f*cloud+.27f*mid+.27f*grain;
            threshold[k]=(byte)Math.round(clamp(.4f-1.35f*(f-.5f))*255);
            int tone=(int)(.5f+(.43f*mid+.57f*grain)*50);
            color[k]=((204+tone)<<16)|((194+tone)<<8)|(185+tone);
        }
    }

    private static float rnd(int x,int y,int seed){
        int n=seed+x*0x9e3779b9+y*0x76a4cc1b;
        n^=n>>>16;n*=0x7feb352d;n^=n>>>15;n*=0x846ca68b;
        return ((n^(n>>>16))>>>8)*0x1.0p-24f;
    }
    private static float clamp(float a){return Math.clamp(a,0f,1f);}
    private static float curve(float a){a=clamp(a);return a*a*(3-2*a);}
    void paint(float[] f,int[] pixels){
        int s=Weathering.CAP;
        for(int y=0,k=0;y<span;y++)for(int x=0;x<span;x++,k++){
            float across=curve((x/(float)span-.5f)*2+.5f);
            float along=curve(((y/(float)span-.5f)*3.38f+middle)*.38f+.5f);
            float near=f[s]+(f[s+1]-f[s])*across,far=f[s+2]+(f[s+3]-f[s+2])*across;
            float level=near+(far-near)*along;
            int a=Math.round(249*curve(level*6)*curve((level+.105f-(threshold[k]&255)/255f)*4.86f));
            pixels[x0+x+(y0+y)*stride]=a==0?0:(a<<24)|color[k];
        }
    }
    // Optional linkage is reached only after the BCT1 format was confirmed.
    private static final class State {
        static float frame(PickupTruckEntity t,float partial){
            float height=badlands.camp.TentClient.deployed(t,partial);
            float privacy=badlands.camp.TentClient.privacy(t,partial);
            return clamp(height)*6*(1+clamp(privacy));
        }
    }
    void draw(PickupTruckEntity e,float partial,VertexConsumer out,Matrix4f pos,Matrix3f normal,int light,float distance){
        float frame=State.frame(e,partial);
        int low=(int)frame;
        float[] a=poses[low],b=poses[Math.min(12,low+1)];
        for(int i=0;i<points.length;i++)points[i]=a[i]+(b[i]-a[i])*(frame-low);
        var n=new Vector3f();var lit=new Vector3f();
        int alpha=Math.round(255*clamp((74-distance)/16));
        float offset=.0018f+distance*.000055f;
        for(int i=0;i<points.length;i+=12){
            normal(points,i,i+3,i+6,n);
            if(n.lengthSquared()<1e-15f || n.y<=0)continue;
            n.normalize();normal.transform(n,lit).normalize();
            for(int j=i;j<i+12;j+=3){
                int k=j/3*2;
                out.addVertex(pos,points[j]+n.x*offset,points[j+1]+n.y*offset,points[j+2]+n.z*offset)
                        .setColor(255,255,255,alpha).setUv(uv[k],uv[k+1])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(lit.x,lit.y,lit.z);
            }
        }
    }
}
