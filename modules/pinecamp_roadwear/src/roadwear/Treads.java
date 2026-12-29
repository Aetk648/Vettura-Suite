package roadwear;

import java.util.UUID;

/** A separate square for the tyre sidewall and a periodic strip for the tread
 * of each wheel. These share the body texture, avoiding extra render types.
 * The tread strip wraps in angle. Pixels at both ends match across the seam. */
public final class Treads {
    public static final int W=52, H=70, PERIOD=44;
    public final int stride,base,columns,count,height;
    private final int[] at,clay,ice;
    private final byte[] clod,flake;

    public Treads(Surface s,UUID id){
        stride=s.width;base=s.height;columns=Math.max(1,stride/W);
        count=s.body.aircraft()?0:Math.min(Weathering.MAX_WHEELS,s.body.axles().length*2);
        height=base+H*((count+columns-1)/columns);
        int n=count*W*H;
        at=new int[n];clay=new int[n];ice=new int[n];clod=new byte[n];flake=new byte[n];
        int seed=id.hashCode();
        for(int i=0,k=0;i<count;i++){
            int offset=x(i)+y(i)*stride;
            int salt=seed+i*98731;
            for(int v=0;v<H;v++)for(int u=0;u<W;u++,k++){
                at[k]=offset+v*stride+u;
                boolean tread=v>=W;
                int q=tread?Math.floorMod(u-4,PERIOD):u;
                float patch=field(salt,q/4,v/4),grain=field(salt+9,q,v);
                float crumb=field(salt-31,q/2,v/2), sparkle=field(salt+56,v,q);
                float edge=(float)Math.hypot(u-25.5,v-25.5)/24f;
                float radial=tread?1:curve((edge-.48f)*2.2f);
                float ridge=tread?Math.abs(v-60.5f)/9:radial;
                float clump=.23f*patch+.34f*crumb+.30f*grain+.13f*sparkle;
                float cut=(tread?.76f:.96f)-.27f*radial-.12f*ridge;
                // Keep inner lettering and rubber showing through. Recesses
                // retain crystalline flecks even when the high points shed.
                clod[k]=threshold(cut-.19f*radial-1.96f*(clump-.5f)+.10f);
                flake[k]=threshold(cut+.035f-2.38f*(clump-.5f)-.09f*sparkle+.12f);
                float dark=curve(.4f*grain+.24f*patch+.36f*sparkle);
                clay[k]=Patina.pigment(0x2a201c,0xab7950,dark);
                ice[k]=Patina.pigment(0x7796b3,0xf4fbff,curve(.29f*grain+.30f*patch+.44f*sparkle+.075f));
            }
        }
    }
    public int x(int index){return index%columns*W;}
    public int y(int index){return base+index/columns*H;}
    private static float field(int s,int x,int y){
        int a=Patina.mix(s^x*0x39a0c599^y*0x76a4cc1b);
        return (a>>>8)*0x1.0p-24f;
    }
    private static float curve(float x){
        x=Math.clamp(x,0,1);return x*x*(3-2*x);
    }
    private static byte threshold(float f){return (byte)Math.round(Math.clamp(f,0,1.25f)*204);}
    public void paint(float[] values,int[] dst){
        if(values.length<Weathering.SIZE)return;
        for(int i=0,k=0;i<count;i++){
            float mud=values[Weathering.RUBBER_MUD+i], snow=values[Weathering.RUBBER_SNOW+i];
            float stain=curve(mud*6),freeze=curve(snow*6);
            for(int end=k+W*H;k<end;k++){
                int p=0;
                if(mud>0){
                    float amount=curve((mud+.109f-(clod[k]&255)/204f)*4.45f);
                    p=Patina.over(0,clay[k],stain*(.085f*mud+amount*.855f));
                }
                if(snow>0){
                    float amount=curve((snow+.101f-(flake[k]&255)/204f)*5f);
                    p=Patina.over(p,ice[k],freeze*(.048f*snow+amount*.925f));
                }
                dst[at[k]]=p;
            }
        }
    }
}
