package borealis.living;

import com.antaurora.vettura.api.VetturaVehicle;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One set of geometry is used for highlighting, server-side validation and sleeping. */
final class Furniture {
    private Furniture() {}
    static final int DRAWERS=16, COUNT=DRAWERS+4, ALL=(1<<DRAWERS)-1;
    static final double REACH=3.25, SLIDE=.45;
    static final double FLOOR;
    static final String[] LABELS=new String[COUNT];
    static final Vec3[] BEDS=new Vec3[COUNT-DRAWERS];
    private static final AABB[] CLOSED=new AABB[COUNT];
    private static final AABB[] OPEN=new AABB[DRAWERS];

    static DataInputStream resource(String path) throws IOException {
        var stream=Furniture.class.getResourceAsStream("/assets/"+Living.ID+"/"+path);
        if(stream==null)throw new IOException("Missing Z07 resource "+path);
        return new DataInputStream(stream);
    }

    static {
        try(var in=resource("layout.bin")) {
            FLOOR=in.readDouble();
            for(int i=0;i<COUNT;i++) {
                double x=in.readDouble(), X=in.readDouble(), y=in.readDouble(), Y=in.readDouble();
                double z=in.readDouble(), Z=in.readDouble();
                LABELS[i]=new String(in.readNBytes(in.readUnsignedShort()),StandardCharsets.UTF_8);
                CLOSED[i]=new AABB(x,y,z,X,Y,Z);
                if(i<DRAWERS) {
                    OPEN[i]=CLOSED[i].expandTowards(SLIDE*direction(i),0,0);
                } else {
                    BEDS[i-DRAWERS]=new Vec3((x+X)*.5,Y+.045,z+.29);
                }
            }
            if(in.read()!=-1)throw new IOException("Trailing furniture data");
        } catch(IOException e) {
            throw new IllegalStateException("Invalid Z07 cabin layout",e);
        }
    }

    static int direction(int i) {
        return CLOSED[i].maxX<0 ? 1 : -1;
    }

    static int pick(Player p,VetturaVehicle v,int mask) {
        if(p==null || p.isSleeping() || p.isPassenger() || !Cabin.inside(p,v))return -1;
        var eye=Cabin.eyes(p,v);
        var dir=Cabin.look(p,v);
        if(!Double.isFinite(eye.lengthSqr()+dir.lengthSqr()) || Math.abs(dir.lengthSqr()-1)>.05)return -1;
        var end=eye.add(dir.scale(REACH));
        int selected=-1;
        double nearest=REACH*REACH;
        for(int i=0;i<COUNT;i++) {
            var box=i<DRAWERS && (mask&(1<<i))!=0 ? OPEN[i] : CLOSED[i];
            if(i<DRAWERS && dir.x*direction(i)>=0)continue;
            var point=box.clip(eye,end);
            if(point.isEmpty())continue;
            double dist=point.get().distanceToSqr(eye);
            if(dist<nearest) {
                nearest=dist;
                selected=i;
            }
        }
        return selected;
    }
}
