package roadwear;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Vehicle-local box projection. Paint swatches in the original packs are often
 * shared by a dozen panels. Project on the closed, undamaged body once, then
 * carry those coordinates with the actual bent vertices and articulated bones.
 */
public final class Surface {
    public static final int STRIDE=10; // index, opacity, four pairs of u/v
    public interface Part {
        Object key();
        String name();
        int faces();
        int size(int face);
        float xyz(int face,int corner,int axis);
        float normal(int face,int axis);
    }
    public record Body(float front, float back, float half, float height, float sill,
                       float radius, float[] axles, boolean aircraft) {
        public Body {
            if(!Float.isFinite(front+back+half+height+sill+radius) ||
               front>=back || half<=0 || height<=0 || radius<=0) throw new IllegalArgumentException("Vehicle envelope");
        }
        public float length(){return back-front;}
    }
    private static final Pattern SKIP=Pattern.compile(
        "glass|pane$|windshield|window|mirror|optic|lamp|light|glow|lens|beacon|amber|signal|blinker|badge|decal|"+
        "plate|emblem|sticker|number|letter|wiper|seat|bedding|upholstery|mattress|curtain|sofa|table|lounge|"+
        "living|appliance|kitchen|fridge|galley|cabinet|wallpaper|screen|dash|gauge|steering|canvas|tent_|awning|"+
        "rotor|spare|_reserve$|_tarpaulin|_tarp$|tyre|tire|wheel|rim$|hub$|axles|undercarriage|sump|drive$|engine|diesel$|powerpack|"+
        "susp_|underside|liner|_patina|_kit$|_rack|luggage|coupler|exhaust|antenna|handrail|chain|hook|cable");
    private static final Pattern METAL=Pattern.compile(
        "_paint2?$|_shell|_hull|_panel|_bonnet|_coach|_sill|_pillar|_skin|_door$|_apron|_lid|_tail|_gate$|"+
        "_fascia|_hood|_nose|_husk|_bed$|_roof$|_fender|_fairing|_header|_cover|_body|_bumper|_module|"+
        "_livery|_camper|_trailer|_freight|_cistern|_tank|_airframe|_doorway|_hatch|_leaf|_gate|_cab$");
    /** Rendering only needs the coordinates. The per-pixel projection buffers
     * become collectable as soon as the worker finishes preparing a vehicle. */
    public record Atlas(int width,int height,int faceCount,IdentityHashMap<Object,float[]> faces){}
    public Atlas atlas(){return new Atlas(width,height,faceCount,faces);}

    public final Body body;
    public final int width,height,len,high,wide;
    public final float scale,x0,z0;
    public final IdentityHashMap<Object,float[]> faces=new IdentityHashMap<>();
    public final float[] depth;
    public final int[] panel;
    public int faceCount;

    public Surface(Body b,List<? extends Part> parts) {
        body=b;
        float length=b.length()+.8f, breadth=b.half*2+.66f, tall=b.height+.43f;
        scale=Math.min(37f,(float)Math.sqrt(151000/((length+breadth)*(2*tall+breadth))));
        x0=-breadth*.5f;
        z0=b.front-.4f;
        len=4+(int)Math.ceil(length*scale);
        wide=4+(int)Math.ceil(breadth*scale);
        high=4+(int)Math.ceil(tall*scale);
        width=len+wide; height=2*high+wide;
        if(width>2048 || height>2048) throw new IllegalArgumentException("Unsupported body aspect ratio");
        depth=new float[width*height];
        panel=new int[width*height];
        Arrays.fill(depth,-10000);
        int index=0;
        for(Part p:parts) add(p,++index);
    }
    public int plane(int x,int y){
        return y>=2*high ? 4 : (x>=len?2:0)+(y>=high?1:0);
    }
    private void add(Part part,int index) {
        String name=part.name().toLowerCase(Locale.ROOT);
        if(SKIP.matcher(name).find())return;
        boolean metal=METAL.matcher(name).find() || name.equals("paint") || name.equals("paint2");
        boolean paint=name.endsWith("paint") || name.endsWith("paint2");
        float[] uv=new float[STRIDE*part.faces()];
        float[] px=new float[4],py=new float[4],pz=new float[4];
        int at=0;
        for(int f=0;f<part.faces();f++) {
            int n=part.size(f);
            if(n<3 || n>4)continue;
            float nx=part.normal(f,0),ny=part.normal(f,1),nz=part.normal(f,2);
            float ax=Math.abs(nx),az=Math.abs(nz);
            if(ny<-.58f)continue;
            int plane=ny>=Math.max(ax,az)?4:ax>az?(nx<0?0:1):(nz<0?2:3);
            float minU=Float.MAX_VALUE,maxU=-minU,minV=minU,maxV=-minU;
            float dist=0;
            for(int i=0;i<n;i++){
                float x=part.xyz(f,i,0),y=part.xyz(f,i,1),z=part.xyz(f,i,2);
                px[i]=2+((plane==2 || plane==3)?len+(x-x0)*scale:(z-z0)*scale);
                py[i]=2+(plane==4?2*high+(x-x0)*scale:(plane%2)*high+y*scale);
                pz[i]=switch(plane){case 0 -> -x;case 1 -> x;case 2 -> -z;case 3 -> z;default -> y;};
                dist+=pz[i];
                minU=Math.min(minU,px[i]);maxU=Math.max(maxU,px[i]);
                minV=Math.min(minV,py[i]);maxV=Math.max(maxV,py[i]);
            }
            float area=Math.abs(cross(px,py,0,1,2));
            if(n==4)area+=Math.abs(cross(px,py,0,2,3));
            if(!(area>(paint?.0017f:metal?.0048f:.018f)*scale*scale))continue;
            if((maxV-minV)<.024f*scale || (maxU-minU)<.024f*scale)continue;
            int u0=(plane==2||plane==3)?len:0, u1=u0==0?len:width;
            int v0=plane==4?2*high:high*(plane%2), v1=plane==4?height:v0+high;
            if(minU<u0 || maxU>=u1 || minV<v0 || maxV>=v1)continue;
            dist/=n;
            float centre=(body.front+body.back)*.5f;
            if(plane<=1 && dist<body.half*(body.aircraft?.12f:paint?.35f:metal?.54f:.72f))continue;
            if(plane==2 && dist+centre<body.length()*(paint?.12f:.22f))continue;
            if(plane==3 && dist-centre<body.length()*(paint?.12f:.22f))continue;
            if(plane==4 && dist<body.sill+.16f)continue;
            if((plane<=3 && (minV+maxV-2*v0-4)*.5f<scale*(body.aircraft?.39f:body.sill*.42f)))continue;
            uv[at++]=f;uv[at++]=paint?1:metal?.97f:.74f;
            for(int i=0;i<4;i++){
                int j=Math.min(i,n-1);
                uv[at++]=px[j]/width;
                uv[at++]=py[j]/height;
            }
            rasterize(px,py,pz,1,2,index);
            if(n==4)rasterize(px,py,pz,2,3,index);
        }
        if(at>0){
            faces.put(part.key(),Arrays.copyOf(uv,at));
            faceCount+=at/STRIDE;
        }
    }
    private static float cross(float[] x,float[] y,int a,int b,int c){
        return (x[b]-x[a])*(y[c]-y[a])-(x[c]-x[a])*(y[b]-y[a]);
    }
    private void rasterize(float[] x,float[] y,float[] z,int b,int c,int piece) {
        float det=cross(x,y,0,b,c);
        if(Math.abs(det)<.001f)return;
        int x1=(int)Math.min(x[0],Math.min(x[b],x[c])),x2=(int)Math.max(x[0],Math.max(x[b],x[c]));
        int y1=(int)Math.min(y[0],Math.min(y[b],y[c])),y2=(int)Math.max(y[0],Math.max(y[b],y[c]));
        float xb=x[b]-x[0],xc=x[c]-x[0],yb=y[b]-y[0],yc=y[c]-y[0];
        for(int j=y1;j<=y2;j++)for(int i=x1;i<=x2;i++){
            float u=i+.5f-x[0],v=j+.5f-y[0];
            float s=(u*yc-v*xc)/det,t=(v*xb-u*yb)/det;
            if(s<-.0001f || t<-.0001f || s+t>1.0001f)continue;
            float d=z[0]+s*(z[b]-z[0])+t*(z[c]-z[0]);
            int k=i+j*width;
            if(d>=depth[k]){
                depth[k]=d;
                panel[k]=piece;
            }
        }
    }
    /** Stronger corrosion on sill seams, wheel arch lips and panel breaks. */
    public float edge(int k) {
        float edge=0;
        int a=panel[k];
        for(int dir=0;dir<4;dir++){
            int step=dir<2?(dir==0?1:-1):(dir==2?width:-width);
            for(int j=1;j<=3;j++){
                int at=k+step*j;
                if(at<0||at>=panel.length||panel[at]!=a||Math.abs(depth[k]-depth[at])>.053f*j){
                    edge=Math.max(edge, j==1?1:j==2?.56f:.21f);
                    break;
                }
            }
        }
        return edge;
    }
}
