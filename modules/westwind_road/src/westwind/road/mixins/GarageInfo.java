package westwind.road.mixins;

import com.antaurora.vettura.client.vehicle.VehicleSpawnerScreen;
import com.antaurora.vettura.vehicle.VehicleType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import westwind.road.Entry;
import java.util.ArrayList;
import java.util.List;

// Feed the existing spawner's own rows. It remains responsible for its font,
// scaling, colours and all placement. No replacement screen or rendering loop.
@Mixin(value=VehicleSpawnerScreen.class,remap=false)
abstract class GarageInfo {
    @Shadow private VehicleType vehicleType;
    @Shadow private float sliderY;
    @Unique private static Component westwind$msg(String key,Object... args){
        return Component.translatable("detail.westwind."+key,args);
    }
    @Unique private static Component[] westwind$pair(String key,Component value){
        return new Component[]{westwind$msg(key),value};
    }
    @Unique private static Component[] westwind$pair(String key,String value){
        return westwind$pair(key,westwind$msg(value));
    }
    @Unique private boolean westwind$passive(){
        Entry entry=Entry.of(vehicleType);return entry!=null&&!entry.powered();
    }
    @Inject(method="specs",at=@At("RETURN"),cancellable=true)
    private void westwind$specs(CallbackInfoReturnable<List<Component[]>> cir){
        Entry entry=Entry.of(vehicleType);
        if(entry==null||(!entry.home()&&!entry.trailer()&&!entry.hitch()&&!entry.tractor()))return;
        var layout=vehicleType.layout;
        int slots=layout.storage.stream().mapToInt(bay -> 9*bay.rows()).sum()+(entry.home()?108:0);
        var rows=new ArrayList<Component[]>();
        if(entry.powered()){
            for(var row:cir.getReturnValue()){
                String key=row[0].getContents() instanceof TranslatableContents t?t.getKey():"";
                if(key.endsWith(".spec.seats")){
                    rows.add(westwind$pair("people",westwind$msg("size",layout.seats.length,slots)));
                }else if(key.endsWith(".spec.tank")){
                    rows.add(new Component[]{row[0],westwind$msg("liter",Math.round(vehicleType.spec.tank))});
                }else rows.add(row);
            }
        }else if(entry.trailer()){
            var size=String.valueOf(slots);
            rows.add(westwind$pair("kind",entry.home()?"egg":entry.semi()?"semi":"trailer"));
            rows.add(westwind$pair("powered","unpowered"));
            rows.add(westwind$pair("weight",westwind$msg("weight_value",Math.round(vehicleType.spec.mass))));
            rows.add(westwind$pair("not_seated","seat_count"));
            rows.add(westwind$pair("gates",westwind$msg("gate_count",layout.storage.size())));
            rows.add(westwind$pair("capacity",westwind$msg("slots",size)));
            rows.add(entry.home()?westwind$pair("sleep","beds"):westwind$pair("gate",entry.n()==150?"deck":"open"));
            rows.add(westwind$pair("towby",entry.semi()?"hauler":"matched"));
        }
        cir.setReturnValue(rows);
    }
    @ModifyArgs(method="info",at=@At(value="INVOKE",ordinal=1,
        target="Lcom/antaurora/vettura/client/vehicle/VehicleSpawnerScreen;section(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/Component;FFF)V"))
    private void westwind$replaceFuel(Args args){
        Entry entry=Entry.of(vehicleType);
        if(entry==null||entry.powered())return;
        args.set(1,westwind$msg("location"));
        args.set(2,westwind$msg(entry.semi()?"pin":"tongue"));
    }
    @ModifyArg(method="info",at=@At(value="INVOKE",ordinal=1,
        target="Lcom/antaurora/vettura/client/vehicle/VehicleSpawnerScreen;line(Lnet/minecraft/client/gui/GuiGraphics;Ljava/lang/String;FFFFI)V"),index=1)
    private String westwind$notes(String previous){
        Entry entry=Entry.of(vehicleType);
        if(entry==null)return previous;
        if(entry.powered())return westwind$msg(entry.home()?"living":entry.tractor()?"fifth":entry.hitch()?"hitch":"no_hitch").getString();
        for(var key:net.minecraft.client.Minecraft.getInstance().options.keyMappings)
            if("key.pinecamp_hitch.use".equals(key.getName()))
                return westwind$msg("couple",key.getTranslatedKeyMessage()).getString();
        return westwind$msg("missing").getString();
    }
    @Inject(method="slider",at=@At("HEAD"),cancellable=true)
    private void westwind$noFuelBar(CallbackInfo ci){
        if(westwind$passive())ci.cancel();
    }
    @Inject(method="info",at=@At("RETURN"))
    private void westwind$noFuelHit(CallbackInfo ci){
        if(westwind$passive())sliderY=-8192;
    }
}
