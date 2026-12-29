package westwind.road.mixins;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import westwind.road.Entry;

@Mixin(targets="sandline.Riverbend",remap=false)
abstract class BarMap {
    @Shadow private static void put(String id,double pin,double w,double len,double h){throw new AssertionError();}
    @Inject(method="<clinit>",at=@At("TAIL"))
    private static void westwind$register(CallbackInfo ci){
        for(var e:Entry.MAP.values())if(e.pin()!=0)put(e.id().toString(),e.pin(),e.w(),e.tail(),e.h());
    }
}
