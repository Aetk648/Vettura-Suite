package badlands.camp;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** One immutable track per model. The two end poses and the open midpoint
 * share their material coordinates and indices with every in-between pose. */
final class TentMesh {
    final int steps;
    final float[] uv;
    final int[] corners;
    final byte[] lamps;
    final float[][] frames;
    private final float[] scratch;

    TentMesh(String model) {
        var raw=TentMesh.class.getResourceAsStream("/assets/badlands_camp/"+model+".bin");
        if(raw==null)throw new IllegalStateException("Missing Badlands tent model "+model);
        try(var in=new DataInputStream(new BufferedInputStream(raw))) {
            if(in.readInt()!=0x42435431)throw new IOException("Expected BCT1");
            steps=in.readInt();
            int count=in.readInt(), quads=in.readInt();
            if(steps!=6 || count<=0 || count>65536 || quads<=0 || quads>32768)
                throw new IOException("Bad tent geometry dimensions");
            uv=new float[count*2];
            for(int i=0;i<uv.length;i++)uv[i]=in.readFloat();
            corners=new int[quads*4];
            for(int i=0;i<corners.length;i++) {
                int k=in.readInt();
                if(k<0 || k>=count)throw new IOException("Bad tent corner");
                corners[i]=k;
            }
            lamps=new byte[quads];
            in.readFully(lamps);
            frames=new float[2*steps+1][count*3];
            for(float[] xyz:frames)for(int i=0;i<xyz.length;i++)xyz[i]=in.readFloat();
            scratch=new float[count*3];
            if(in.read()!=-1)throw new IOException("Unexpected data after tent frames");
        }catch(IOException ex){throw new UncheckedIOException("Cannot read Badlands "+model,ex);}
    }

    /** Called on the render thread. Consume the returned points immediately,
     * before sampling a different truck of the same model. */
    float[] sample(float deployed,float privacy) {
        // When the blinds were closed they roll up before the roof travels,
        // then return to their saved position after re-opening.
        float frame=Math.clamp(deployed,0f,1f)*steps*(1+Math.clamp(privacy,0f,1f));
        int k=(int)frame;
        float fraction=frame-k;
        float[] a=frames[k];
        if(fraction==0)return a;
        float[] b=frames[k+1];
        for(int i=0;i<a.length;i++)scratch[i]=a[i]+fraction*(b[i]-a[i]);
        return scratch;
    }
}
