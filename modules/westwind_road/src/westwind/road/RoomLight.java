package westwind.road;
import com.antaurora.vettura.client.vehicle.PickupTruckRenderer;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;

/** Draw-time only. No level light sources, terrain edits, global gamma changes or saved state. */
public final class RoomLight {
    private RoomLight() {}
    public static int level(PickupTruckEntity truck) {
        if(PickupTruckRenderer.preview || truck==null)return 0;
        var entry=Entry.of(truck);
        if(entry==null)return 0;
        boolean coach=switch(entry.n()){case 73,74,75,110 -> true; default -> false;};
        if(!entry.home()&&!coach)return 0;
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null || mc.level!=truck.level() || mc.gameRenderer==null)return 0;
        var p=truck.local(mc.gameRenderer.getMainCamera().getPosition());
        if(coach){
            // Keep the driver and the windshield dark. Only the passenger aisle
            // behind the first two cab seats receives a soft reading light.
            var layout=truck.layout();
            if(layout.seats.length<3)return 0;
            double inside=Math.min(layout.seats[0].f()-.52-p[0],entry.tail()+p[0]);
            inside=Math.min(inside,entry.w()-Math.abs(p[1]));
            inside=Math.min(inside,Math.min(p[2]-layout.cabFloor,entry.h()-p[2]));
            return fade(inside,10);
        }
        var site=Camp.get(Camp.id(entry.id()));
        return site==null?0:level(site,p[1],p[2],-p[0]);
    }
    public static int level(Camp site,double x,double y,double z) {
        double inside=Math.min(site.width()-Math.abs(x),Math.min(z-site.front(),site.rear()-z));
        inside=Math.min(inside,Math.min(y-site.floor(),site.floor()+2.08-y));
        return fade(inside,12);
    }
    private static int fade(double inside,int amount){
        if(inside<=0)return 0;
        double d=Math.min(1,inside/.24);
        return (int)Math.round(amount*d*d*(3-2*d));
    }
    public static int fill(int packed,int floor) {
        return floor<=LightTexture.block(packed)?packed:LightTexture.pack(floor,LightTexture.sky(packed));
    }
}
