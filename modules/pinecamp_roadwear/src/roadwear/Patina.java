package roadwear;

import java.util.UUID;

/** A fixed per-vehicle field of initiation thresholds, like a height map.
 * Driving and damage move a continuous front through it. Time never enters
 * the noise functions, so chips keep their coordinates as they spread or heal. */
public final class Patina {
    private final int seed,canopy;
    private final int[] location,soilColor,oxideColor;
    private final float[] soilStart,oxideStart,veil;
    private final byte[] zone, weight,side,rear,mudLine,snowLine,skyLine;
    private final int[] muck,snow;
    private final float[] strength=new float[8];

    public Patina(Surface s,UUID id){this(s,id,0);}
    public Patina(Surface s, UUID id,int canopy) {
        this.canopy=canopy;
        long u=id.getMostSignificantBits(),v=id.getLeastSignificantBits();
        seed=mix((int)(u^(u>>>32)^Long.rotateLeft(v,19)^v>>>32));
        int count=0;
        for(int i:s.panel) if(i!=0) count++;
        location=new int[count]; soilColor=new int[count]; oxideColor=new int[count];
        soilStart=new float[count]; oxideStart=new float[count]; veil=new float[count];
        zone=new byte[count]; weight=new byte[count];
        side=new byte[count];rear=new byte[count];
        mudLine=new byte[count];snowLine=new byte[count];skyLine=new byte[count];
        muck=new int[count];snow=new int[count];
        for(int k=0,n=0;k<s.panel.length;k++)if(s.panel[k]!=0) {
            location[n]=k;
            grow(s,k,n++);
        }
    }
    public int pixels(){return location.length;}
    static int mix(int a){
        a^=a>>>16; a*=0x7feb352d;
        a^=a>>>15; a*=0x846ca68b;
        return a^(a>>>16);
    }
    private float rnd(int x,int y,int salt){
        return (mix(seed^x*0x39a0c599^y*0x76a4cc1b^salt*0x9e3779b9)>>>8)*0x1.0p-24f;
    }
    private static float clip(float f){return f<0?0:f>1?1:f;}
    private static float hermite(float f){return f*f*(3-2*f);}
    private static float curve(float f){return hermite(clip(f));}
    private static float lerp(float a,float b,float t){return a+(b-a)*t;}
    private float noise(float x,float y,int salt){
        int i=(int)Math.floor(x),j=(int)Math.floor(y);
        float a=hermite(x-i), b=hermite(y-j);
        return lerp(lerp(rnd(i,j,salt),rnd(i+1,j,salt),a),
                    lerp(rnd(i,j+1,salt),rnd(i+1,j+1,salt),a),b);
    }
    private static float sq(float a){return a*a;}
    static int pigment(int a,int b,float t){
        int r=(int)lerp(a>>16,b>>16,t), g=(int)lerp(a>>8&255,b>>8&255,t), blue=(int)lerp(a&255,b&255,t);
        return (r<<16)|(g<<8)|blue;
    }
    private void grow(Surface s,int k,int n){
        Surface.Body b=s.body;
        int ix=k%s.width,iy=k/s.width,p=s.plane(ix,iy),h=p*53;
        float d=s.depth[k],edge=s.edge(k);
        float u=(ix-1.5f-(p==2||p==3?s.len:0))/s.scale;
        float v=(iy-1.5f-(p==4?2*s.high:(p%2)*s.high))/s.scale;
        float x=p==0?-d:p==1?d:(p==4?v:u)+s.x0;
        float y=p==4?d:v;
        float z=p==2?-d:p==3?d:u+s.z0;
        // Match the clockwise Vettura octants, preserving which side took the hit.
        float fx=x/b.half(), fz=(b.front()+b.back()-2*z)/b.length();
        float angle=8+(float)(Math.atan2(fx,fz)*4/Math.PI);
        int lo=(int)angle;
        zone[n]=(byte)(lo&7);
        weight[n]=(byte)Math.round(255*hermite(angle-lo));
        float grain=rnd(ix,iy,h+1), fine=rnd(ix,iy,h+2), flake=rnd(ix,iy,h+3);
        float large=noise(u*2.3f,v*2.8f,h+4);
        float mid=noise(u*7.7f,v*8.5f,h+5);
        float crumb=noise(u*16,v*17,h+6);
        float trace=noise(u*24,v*2.6f,h+7);
        float streak=curve((trace-.68f)*4.8f)*curve((mid*.3f+large*.7f-.41f)*4.4f);
        float cloud=.41f*large+.28f*mid+.18f*crumb+.13f*fine;
        float radius=b.radius();
        float lower=1-curve((y-b.sill()+.085f+(.5f-cloud)*.36f)/(.39f+radius*.93f));
        float spray=0;
        if(p<2)for(float axle:b.axles()) {
            float a=(z-axle)/radius, r=(y-radius)/radius;
            float lip=1-curve(Math.abs((float)Math.sqrt(a*a+r*r)-1.2f)/.56f);
            // The plume fans up and back; small spots sit above the main mud band.
            float fan=clip(1-sq((a-1.1f-.64f*r)/1.48f)-sq((r-.45f)/1.61f));
            spray=Math.max(spray,Math.max(lip,fan*.94f));
        }
        if(b.aircraft()){lower*=.55f;spray=0;}
        if(p==4){lower*=.25f;streak*=.18f;}
        float dirt=clip(.80f*lower+.56f*spray+.09f*edge+.12f*streak);
        float silt=.29f*mid+.26f*cloud+.21f*trace+.24f*grain;
        float spat=sq(sq(sq(fine)));
        soilStart[n]=1.38f-.594f*dirt-1.19f*(silt-.36f)-spat*(.25f+.26f*dirt);
        float scratches=0;
        if(p!=4) {
            float stripe=noise(u*1.55f,(v+.14f*u)*36,h+8);
            scratches=curve((stripe-.82f)*8)*curve((mid-.32f)*4);
        }
        float bleed=.55f*cloud+.22f*crumb+.23f*flake;
        // Salt clings to vulnerable seams in clusters. Avoid a uniform dark outline
        // around every window and keep the upper body a readable paint colour.
        float seam=edge*(.204f+.19f*large);
        oxideStart[n]=1.285f-seam-.125f*dirt-.173f*streak-.295f*scratches
                -1.24f*(bleed-.5f)-.255f*sq(sq(sq(grain)));
        // Individual flecks and the edges of rust scales are chosen only once.
        int soil=pigment(0x44372e,0xb99e78,clip(.48f*grain+.32f*large+.2f*flake));
        if(flake>.84f)soil=pigment(0x8c7759,0xd6b98b,mid);
        if(grain>.89f&&fine>.4f)soil=pigment(0x27211d,0x655142,mid);
        soilColor[n]=soil;
        float temper=clip(.32f*mid+.43f*fine+.25f*trace);
        int oxide=pigment(0x3c241c,0xad5935,temper);
        if(flake<.18f)oxide=pigment(0x342f2b,0x74634e,mid);
        if(fine<.13f)oxide=pigment(0x272320,0x513329,crumb);
        if((scratches>.35f || grain<.085f) && flake>.52f)oxide=pigment(0x79716a,0xd3b992,fine);
        oxideColor[n]=oxide;
        veil[n]=clip(.045f+.18f*dirt+.05f*edge+.1f*streak+.062f*(trace+mid-1)+.055f*(grain-.5f));
        // The reversible layer follows the car's local coordinates rather than
        // a screen-space noise pattern. Side panes never blend across the car.
        float across=p==0?0:p==1?1:curve(.5f+fx*.96f);
        float along=p==2?0:p==3?1:curve(.5f-fz*1.17f);
        side[n]=quant(across);rear[n]=quant(along);
        float trail=noise(u*6,(v+.39f*u)*20,h+10);
        float dots=clip(.56f*crumb+.34f*flake+.10f*mid);
        float tide=clip(.91f*lower+.72f*spray+.055f*edge+.04f*streak);
        // Broken-out spots above the tide line. Concentrate denser clods
        // behind wheel arches and irregular downward runs near seams.
        float arc=clip(.76f*spray+.43f*lower+.11f*streak);
        float spots=sq(sq(sq(grain)))*(.12f+.33f*arc);
        float clumps=.34f*large+.19f*mid+.16f*trace+.21f*dots+.10f*trail;
        float scatter=clip(.45f*flake+.55f*grain);
        float wetLine=1.49f-.765f*tide-.17f*arc-1.89f*(clumps-.5f)-spots*1.08f
                -.12f*(trail-.5f)-.4f*sq(sq(scatter))*arc;
        float drift=.41f*large+.29f*mid+.20f*crumb+.10f*flake;
        float chill=1.55f-.704f*tide-.177f*spray-.071f*edge-2.01f*(drift-.5f)-spots*.90f
                -.34f*sq(sq(scatter))*arc;
        // Horizontal faces collect snow from the sky. Break up the white
        // sheet with soft ridges, recesses and a dark wet edge on the sides.
        float ledge=(p!=4 && k+s.width<s.panel.length && (s.panel[k+s.width]==0 ||
                s.depth[k]-s.depth[k+s.width]>.048f))?1:0;
        float ridge=noise(u*2.1f,v*5.3f,h+11);
        float capLine=(p==4?.45f-.074f*edge:1.54f-.36f*edge-.41f*ledge)
                -1.25f*(.74f*drift+.26f*ridge-.5f)-.16f*sq(sq(flake));
        if(p==4){
            if(canopy!=0 && y>2.25f && Math.abs(x)<.94f &&
                    (canopy==1?z>-1.17f && z<1.05f:z>-.56f && z<2.43f))capLine=2;
            // No road mud across the roof or inside an open cargo bed.
            wetLine+=.37f;chill+=.29f;
        }
        mudLine[n]=threshold(wetLine);
        snowLine[n]=threshold(chill);
        skyLine[n]=threshold(capLine);
        float dark=clip(.40f*large+.16f*trace+.28f*grain+.16f*crumb);
        int wet=pigment(0x241a18,0x976845,dark);
        wet=pigment(wet,0xc5a076,clip((trail*.27f+fine*.5f+grain*.23f-.62f)*2.3f));
        if(flake<.12f)wet=pigment(wet,0x291f1b,.47f);
        muck[n]=wet;
        float ice=clip(.26f*mid+.24f*grain+.23f*ridge+.27f*flake+(p==4?.085f:0));
        int powder=pigment(0x7b95ae,0xf8fcff,curve(ice*1.32f));
        if(fine>.89f)powder=pigment(powder,0xfafdff,.81f);
        snow[n]=powder;
    }
    private static byte quant(float f){return (byte)Math.round(255*clip(f));}
    private static byte threshold(float f){return quant((f+.14f)/1.48f);}
    private static float emerge(float amount,byte start){
        return amount<=0?0:curve(amount*6.7f)*curve((amount+.25f-(start&255)*(1.48f/255f))*4.8f);
    }
    private float local(float[] v,int i,int n){
        float x=(side[n]&255)*(1/255f),z=(rear[n]&255)*(1/255f);
        return lerp(lerp(v[i],v[i+1],x),lerp(v[i+2],v[i+3],x),z);
    }
    static int over(int base,int rgb,float f){
        if(f<.002f)return base;
        float old=(base>>>24)*(1/255f)*(1-f),alpha=f+old;
        int under=(base&255)<<16|(base&65280)|((base>>>16)&255);
        int c=old>0?pigment(under,rgb,Math.min(1,f/alpha)):rgb;
        return Math.round(255*alpha)<<24|(c&255)<<16|(c&65280)|(c>>>16);
    }

    /** Smooth time response. Quarter lifetime gives conspicuous sill buildup.
     * Health loss can deepen existing patches past the normal driving ceiling. */
    public static float exposure(float age) {
        age=clip(age);
        return (float)(.794*Math.log1p(23*age)/Math.log(24));
    }
    /** dst is NativeImage ABGR. Transparent texels outside the body remain zero. */
    public void paint(float[] finish,int[] dst){
        float age=exposure(finish[Finish.CHANNELS]),body=clip(finish[0]);
        for(int i=0;i<8;i++){
            float own=clip(finish[i+1]);
            float near=Math.max(clip(finish[1+((i+7)&7)]),clip(finish[1+((i+1)&7)]));
            float damage=1-(1-.82f*body)*(1-.99f*own)*(1-.24f*near);
            strength[i]=age+(1.01f-age)*damage;
        }
        boolean ground=false,packed=false,settled=false,rinsed=false;
        if(finish.length>=Weathering.SIZE)for(int i=0;i<4;i++){
            ground|=finish[Weathering.MUD+i]>0;
            packed|=finish[Weathering.SNOW+i]>0;
            settled|=finish[Weathering.CAP+i]>0;
            rinsed|=finish[Weathering.WASH+i]>0;
        }
        for(int n=0;n<location.length;n++){
            int a=zone[n];
            float amount=lerp(strength[a],strength[(a+1)&7],(weight[n]&255)*(1f/255f));
            float mud=curve((amount-soilStart[n]+.105f)*4.35f);
            float rust=curve((amount-oxideStart[n]+.093f)*5.34f);
            float haze=veil[n]*amount+curve((amount-oxideStart[n]+.29f)*3.2f)*.17f;
            float dirt=lerp(haze,.87f,mud);
            if(rinsed)dirt*=1-.95f*local(finish,Weathering.WASH,n);
            float alpha=lerp(dirt,.984f,rust);
            int pixel=0;
            if(alpha>.003f){
                int c=pigment(soilColor[n],oxideColor[n],Math.min(1f,rust*.984f/alpha));
                pixel=(Math.round(255*alpha*curve(amount*7.5f))<<24)|((c&255)<<16)|(c&0xff00)|(c>>16);
            }
            if(ground){
                float amountMud=local(finish,Weathering.MUD,n);
                float fleck=emerge(amountMud,mudLine[n]);
                pixel=over(pixel,muck[n],lerp(veil[n]*amountMud*.85f,.966f,fleck));
            }
            if(packed || settled){
                float powder=packed?emerge(local(finish,Weathering.SNOW,n),snowLine[n]):0;
                float cap=settled?emerge(local(finish,Weathering.CAP,n),skyLine[n]):0;
                float cover=Math.max(cap,powder);
                if(cover>0){
                    int tint=cover<.6f?pigment(0x7895ac,snow[n],.34f+cover):snow[n];
                    pixel=over(pixel,tint,cover*.986f);
                }
            }
            dst[location[n]]=pixel;
        }
    }
}
