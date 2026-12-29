package sandline;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vettura.vehicle.VehicleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import java.util.Map;
import static java.util.Map.entry;

final class Couplings {
    private Couplings(){}
    record Socket(double forward,double up) {}
    static final ResourceLocation PET=ResourceLocation.parse("sandline:pod3");
    static final ResourceLocation AZURE=ResourceLocation.parse("coastline:azure");
    static final ResourceLocation SAGE=ResourceLocation.parse("coastline:sage");
    static final ResourceLocation EIGHT=ResourceLocation.parse("sandline:dune8");
    static final ResourceLocation TEN=ResourceLocation.parse("sandline:dune10");
    static final ResourceLocation MAN=ResourceLocation.parse("suntrail:man8");
    private static final Socket NONE=new Socket(0,0);

    // Positive distances are on a tongue. A negative socket is measured at
    // the rear crossmember (or at a light truck's existing recovery eye).
    private static Map.Entry<ResourceLocation,Socket> receiver(String id,double rear,double up){
        return entry(ResourceLocation.parse(id),new Socket(-rear,up));
    }
    private static final Map<ResourceLocation,Socket> ANCHORS=Map.ofEntries(
        entry(PET,new Socket(5.38,.902)),entry(AZURE,new Socket(4.06,.56)),entry(SAGE,new Socket(3.68,.56)),
        entry(EIGHT,new Socket(-5.20,.902)),entry(TEN,new Socket(-5.78,.902)),entry(MAN,new Socket(-4.53,.902)),
        receiver("vettura:pickup_t15",2.45,.55),
        receiver("frostline:ram03",3.417,.438),receiver("frostline:bus15",4.103,.53),
        receiver("ridgeline:h1",2.847,.492),receiver("ridgeline:lc80",2.986,.52),
        receiver("pinecamp:sundown",4.103,.53),receiver("rescuecamp:c4500",4.103,.53),
        receiver("rescuecamp:e450",4.103,.53),
        receiver("trailmates:chalet76",3.24,.44),receiver("trailmates:grande77",3.24,.44),
        receiver("outrider:ural",4.91,.48),receiver("outrider:zetros",4.91,.48),
        receiver("polarway:taiga",4.63,.40),receiver("polarway:burlak",4.90,.44),
        receiver("polarway:rusak",4.63,.46),receiver("southpole:kharkov2",6.25,.42),
        receiver("roadcrew:grove142",4.17,.52),receiver("roadcrew:if6",4.17,.52),
        receiver("roadcrew:school",4.17,.52),receiver("roadcrew:sunliner",4.17,.52)
    );
    static Socket socket(PickupTruckEntity truck){
        VehicleType type=truck==null?null:truck.vehicleType();
        if(type==null)return NONE;
        var link=Postline.find(type.id);
        if(link!=null)return new Socket(type.id.equals(link.cab())?-link.fifth():link.king(),link.plane());
        var known=ANCHORS.get(type.id);
        if(known!=null)return known;
        if(Riverbend.debris(truck))return NONE;
        var bar=Riverbend.dimensions(truck);
        if(bar!=null)return new Socket(bar.pin(),.533);
        // Unlisted Vettura cars use a small bumper-mounted adapter.
        if(type.layout==null||type.layout.seats.length==0)return NONE;
        double rear=0;
        for(var b:type.layout.body)rear=Math.min(rear,b.f0());
        return rear<-.1?new Socket(rear-.14,.56):NONE;
    }
    static boolean heavy(PickupTruckEntity truck){
        var id=truck.vehicleType().id;
        return MAN.equals(id)||EIGHT.equals(id)||TEN.equals(id);
    }
    static boolean caravan(PickupTruckEntity pod){
        var id=pod.vehicleType().id;
        return AZURE.equals(id)||SAGE.equals(id);
    }
    static boolean compatible(PickupTruckEntity truck,PickupTruckEntity pod){
        if(socket(truck).forward()>=0 || socket(pod).forward()<=0)return false;
        if(Postline.semi(truck)||Postline.semi(pod)){
            // The flatter fifth wheel cannot carry a drawbar. A longer US
            // trailer uses 23 cm more space forward of its kingpin.
            if(!Postline.cab(truck)||!Postline.box(pod))return false;
            var a=Postline.find(truck);var b=Postline.find(pod);
            return a.fifth()>2||b.king()<5.5;
        }
        if(caravan(pod))return true;
        if(PET.equals(pod.vehicleType().id))return heavy(truck);
        return Riverbend.small(truck)&&Riverbend.small(pod);
    }
    static ResourceLocation quickModel(Player p,PickupTruckEntity truck){
        if(Postline.cab(truck))return Postline.find(truck).box();
        return heavy(truck)?PET:Riverbend.small(truck)?Riverbend.FLAT:truck.local(p.position())[1]>0?SAGE:AZURE;
    }
    static String title(ResourceLocation id){
        var post=Postline.find(id);
        if(post!=null)return post.name()+"半挂车";
        return Riverbend.FLAT.equals(id)?"同色敞斗小拖车":AZURE.equals(id)?"蓝湾 530":SAGE.equals(id)?"森果 HC":"同色集装箱挂车";
    }
    static double rear(PickupTruckEntity pod){
        if(Postline.box(pod))return Postline.find(pod).length()+.82;
        var bar=Riverbend.dimensions(pod);
        if(bar!=null)return bar.length();
        return AZURE.equals(pod.vehicleType().id)?2.60:SAGE.equals(pod.vehicleType().id)?2.12:4.5;
    }
    static boolean inside(PickupTruckEntity pod,Player player){
        if(!player.isAlive()||player.isSpectator())return false;
        double[] pos=pod.local(player.position());
        if(Postline.box(pod))return Math.abs(pos[1])<1.31&&pos[0]<Postline.find(pod).length()&&
            pos[0]>-rear(pod)-.025&&pos[2]>.16&&pos[2]<4.28;
        return Math.abs(pos[1])<1.22&&Math.abs(pos[0])<rear(pod)+.06&&pos[2]>.12&&pos[2]<2.94;
    }
    // The galley also uses I. A ray through the front wall can hit the
    // tow car behind the hob, so suppress hitch targeting for the whole cabin.
    static boolean inCabin(PickupTruckEntity t,Player p){
        if(caravan(t))return inside(t,p);
        double[] loc=t.local(p.position());
        if(loc[2]<.18)return false;
        for(var b:t.vehicleType().layout.body){
            if(loc[0]>b.f0()&&loc[0]<b.f1()&&loc[1]>b.r0()&&loc[1]<b.r1()&&
                loc[2]>=b.y0()-.08&&loc[2]<b.y1())return true;
        }
        return false;
    }
    static boolean occupied(PickupTruckEntity pod){
        for(Player player:pod.level().players())if(inside(pod,player))return true;
        return false;
    }
}
