package sandline;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.Map;

/** Only factory-equipped couplers are included. Positive is the trailer end. */
final class Riverbend {
    static final ResourceLocation FLAT=ResourceLocation.parse("riverbend:rb032_skiff");
    record Bar(double pin,double width,double length,double height){}
    private static final Map<ResourceLocation,Bar> anchors=new HashMap<>();
    private static void put(String s,double pin,double w,double len,double h){
        anchors.put(ResourceLocation.parse(s),new Bar(pin,w,len,h));
    }
    static {
        put("riverbend:rb001_badge", -3.018000, 1.033000, 2.685000, 1.814000);
        put("riverbend:rb002_badge", -3.018000, 1.033000, 2.685000, 1.814000);
        put("riverbend:rb003_crest", -3.168000, 1.046000, 2.835000, 1.833000);
        put("riverbend:rb007_alder", -2.973000, 1.014000, 2.640000, 1.815000);
        put("riverbend:rb015_cedar", -3.116000, 1.018000, 2.783000, 1.902000);
        put("riverbend:rb016_cedar", -3.116000, 1.018000, 2.783000, 1.902000);
        put("riverbend:rb017_dune", -2.568000, 1.007000, 2.051000, 2.104000);
        put("riverbend:rb018_mill", -3.170500, 1.088000, 2.837500, 2.144000);
        put("riverbend:rb019_mill", -3.170500, 1.088000, 2.837500, 2.144000);
        put("riverbend:rb020_utility", -3.204000, 1.098000, 2.871000, 2.167000);
        put("riverbend:rb021_utility", -3.204000, 1.098000, 2.871000, 2.167000);
        put("riverbend:rb022_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverbend:rb023_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverbend:rb024_corps", -3.203000, 1.098000, 2.870000, 2.175000);
        put("riverbend:rb025_corps", -3.203000, 1.098000, 2.870000, 2.175000);
        put("riverbend:rb026_corps", -3.203000, 1.098000, 2.870000, 2.175000);
        put("riverbend:rb027_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverbend:rb028_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverbend:rb029_summit", -3.075000, 1.079000, 2.742000, 2.161000);
        put("riverbend:rb030_meter", -2.983500, 1.025000, 2.650500, 1.839000);
        put("riverbend:rb031_meter", -2.983500, 1.025000, 2.650500, 1.839000);
        put("riverbend:rb032_skiff", 2.708500, 0.950500, 1.342500, 1.123000);
        put("riverbend:rb033_signpost", 2.763000, 0.968500, 1.397000, 2.378000);
        put("riverbend:rb034_tent", 2.803500, 0.977500, 1.437500, 1.791000);
        put("riverbend:rb035_pony", 3.597500, 1.121500, 1.947500, 2.739000);
        put("riverbend:rb036_stock", 3.744000, 1.130000, 2.094000, 2.372000);
        put("riverbend:rb037_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverbend:rb038_rescue", -3.343500, 1.148000, 3.010500, 2.496000);
        put("riverbend:rb039_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverbend:rb040_coach", -3.247000, 1.104500, 2.914000, 2.369000);
        put("riverbend:rb041_coach", -3.247000, 1.104500, 2.914000, 2.369000);
        put("riverbend:rb042_coach", -3.247000, 1.104500, 2.914000, 2.369000);
        put("riverbend:rb043_coach", -3.247000, 1.104500, 2.914000, 2.369000);
        put("riverbend:rb044_coach", -3.247000, 1.104500, 2.914000, 2.369000);
        put("riverbend:rb045_coach", -3.247000, 1.104500, 2.914000, 2.369000);
        put("riverbend:rb046_coach", -3.247000, 1.104500, 2.914000, 2.369000);
        put("riverbend:rb047_coach", -3.247000, 1.104500, 2.914000, 2.369000);
        put("riverwork:rb048_mill", -3.170500, 1.088000, 2.837500, 2.144000);
        put("riverwork:rb049_utility", -3.204000, 1.098000, 2.871000, 2.167000);
        put("riverwork:rb050_utility", -3.204000, 1.098000, 2.871000, 2.167000);
        put("riverwork:rb051_utility", -3.204000, 1.098000, 2.871000, 2.167000);
        put("riverwork:rb052_mill", -3.170500, 1.088000, 2.837500, 2.144000);
        put("riverwork:rb053_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverwork:rb054_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverwork:rb055_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverwork:rb056_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverwork:rb057_corps", -3.203000, 1.098000, 2.870000, 2.175000);
        put("riverwork:rb058_corps", -3.203000, 1.098000, 2.870000, 2.175000);
        put("riverwork:rb059_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverwork:rb060_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverwork:rb061_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverwork:rb062_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverwork:rb063_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb064_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb065_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb066_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb067_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb068_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb069_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb070_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb071_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb072_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb073_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb074_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb075_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb076_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb077_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb078_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb079_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb080_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb081_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb082_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb083_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb084_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb085_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb086_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb087_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb088_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb089_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb090_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb091_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb092_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb093_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb094_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb095_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb096_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb097_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb098_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb099_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb100_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb101_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb102_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb103_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb104_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb105_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb106_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb107_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb108_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb109_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb110_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb111_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb112_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb113_news", -3.226500, 1.110500, 2.893500, 2.446000);
        put("riverwork:rb114_news", -3.226500, 1.110500, 2.893500, 2.446000);
        put("riverwork:rb115_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb116_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb117_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb118_coach", -3.247000, 1.104500, 2.914000, 2.369000);
        put("riverwork:rb119_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb120_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb121_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb122_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb123_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb124_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb125_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverwork:rb126_corps", -3.203000, 1.098000, 2.870000, 2.175000);
        put("riverwork:rb127_camp", -3.173000, 1.087000, 2.840000, 2.131000);
        put("riverwork:rb128_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb129_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb130_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb131_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb132_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb133_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb134_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb135_route", -3.493000, 1.219000, 3.160000, 2.946000);
        put("riverwork:rb136_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb137_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb138_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb139_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb140_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb141_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb142_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb143_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb144_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb145_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb146_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb147_cargo", -3.194000, 1.104500, 2.861000, 2.424000);
        put("riverwork:rb148_badge", -3.018000, 1.033000, 2.685000, 1.814000);
        put("riverwork:rb149_badge", -3.018000, 1.033000, 2.685000, 1.814000);
        put("riverwork:rb150_badge", -3.018000, 1.033000, 2.685000, 1.814000);
        put("riverwork:rb151_badge", -3.018000, 1.033000, 2.685000, 1.814000);
        put("riverwork:rb155_corps", -3.203000, 1.098000, 2.870000, 2.175000);
        put("riverwork:rb156_corps", -3.203000, 1.098000, 2.870000, 2.175000);
        put("riverwork:rb157_route", -3.493000, 1.219000, 3.160000, 2.946000);
    }
    static Bar dimensions(PickupTruckEntity v){
        return v==null||v.vehicleType()==null?null:anchors.get(v.vehicleType().id);
    }
    static Bar forTrailer(ResourceLocation id){return anchors.get(id);}
    static boolean small(PickupTruckEntity v){return dimensions(v)!=null;}
    static double pin(PickupTruckEntity v){
        var bar=dimensions(v);return bar==null?0:bar.pin();
    }
    static boolean debris(PickupTruckEntity v){
        return v!=null&&v.vehicleType()!=null&&"riverwreck".equals(v.vehicleType().id.getNamespace());
    }
    static boolean between(PickupTruckEntity trailer,double[] loc,double extra){
        var d=dimensions(trailer);
        return Math.abs(loc[1]) < (d==null?1.47:d.width()+.23)
            &&loc[0]>(d==null?-4.60:-d.length()-.31)&&loc[0]<(d==null?5.52:d.pin()+.135)+extra
            &&loc[2]>-.49&&loc[2]<(d==null?4.15:d.height()+.25);
    }
}
