package sandline;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Fifth wheels and kingpins share a contact plane. Dimensions are generated
 * with each lorry, including the two independent American tandem wheelbases. */
final class Postline {
    private Postline(){}
    record Dolly(ResourceLocation cab,ResourceLocation box,String name,double fifth,
                  double king,double plane,double length,double axle) {}
    private static final Map<ResourceLocation,Dolly> vehicles=load();
    private static Map<ResourceLocation,Dolly> load(){
        var out=new HashMap<ResourceLocation,Dolly>();
        try(var r=new InputStreamReader(Objects.requireNonNull(Postline.class.getResourceAsStream("/hitch/postline.json")),StandardCharsets.UTF_8)){
            for(var item:JsonParser.parseReader(r).getAsJsonArray()){
                var a=item.getAsJsonArray();
                var d=new Dolly(ResourceLocation.parse(a.get(0).getAsString()),ResourceLocation.parse(a.get(1).getAsString()),a.get(2).getAsString(),
                        a.get(3).getAsDouble(),a.get(4).getAsDouble(),a.get(5).getAsDouble(),a.get(6).getAsDouble(),a.get(7).getAsDouble());
                if(out.put(d.cab,d)!=null||out.put(d.box,d)!=null)throw new IllegalArgumentException("Duplicate unit "+d);
            }
        }catch(IOException ex){throw new UncheckedIOException(ex);}
        return Map.copyOf(out);
    }
    static Dolly find(ResourceLocation key){return key!=null?vehicles.get(key):null;}
    static Dolly find(PickupTruckEntity t){return t!=null&&t.vehicleType()!=null?find(t.vehicleType().id):null;}
    static boolean semi(PickupTruckEntity t){return find(t)!=null;}
    static boolean cab(PickupTruckEntity t){
        var pair=find(t);return pair!=null&&pair.cab().equals(t.vehicleType().id);
    }
    static boolean box(PickupTruckEntity t){
        var pair=find(t);return pair!=null&&pair.box().equals(t.vehicleType().id);
    }
}
