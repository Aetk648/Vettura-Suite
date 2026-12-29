package westwind.road.mixins;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import westwind.road.Camp;
import westwind.road.RoomLight;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Coerce;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

@Mixin(targets="outrider.PineClient",remap=false)
abstract class CoachDraw {
    @Mutable @Final @Shadow private static ResourceLocation[] POLAR_TEXTURES;
    @Mutable @Final @Shadow private static float[][][][] POLAR_PARTS;
    @ModifyVariable(method="drawSet",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private static int westwind$traylight(int original,VertexConsumer vertices,@Coerce Object motion,float pt,
                                         Matrix4f pose,Matrix3f normal,int light,float[][][] parts,boolean twin) {
        for(int i=8;i<=10;i++) {
            if(POLAR_PARTS[i]!=parts)continue;
            var p=pose.origin(new Vector3f());
            return RoomLight.fill(original,RoomLight.level(Camp.get(i),p.x,p.y,p.z));
        }
        return original;
    }
    @Inject(method="<clinit>",at=@At("TAIL"))
    private static void westwind$trays(CallbackInfo ci){
        if(POLAR_PARTS.length!=8||POLAR_TEXTURES.length!=8)throw new IllegalStateException("Check Pinecamp Outrider 1.2.0");
        POLAR_PARTS=Arrays.copyOf(POLAR_PARTS,11);POLAR_TEXTURES=Arrays.copyOf(POLAR_TEXTURES,11);
        for(int j=8;j<=10;j++){
            String path=Camp.get(j).model().getPath();
            POLAR_TEXTURES[j]=ResourceLocation.fromNamespaceAndPath("westwind_road","textures/"+path+".png");
            float[][][] trays=POLAR_PARTS[j]=new float[12][][];
            try(var stream=Camp.class.getResourceAsStream("/assets/westwind_road/"+path+".bin")){
                if(stream==null)throw new IOException("Missing tray mesh "+path);
                var in=new DataInputStream(stream);
                for(int i=0;i<trays.length;i++){
                    int count=in.readInt();
                    if(count!=43)throw new IOException("Unexpected face count "+i);
                    trays[i]=new float[count][23];
                    for(float[] face:trays[i])for(int k=0;k<face.length;k++)face[k]=in.readFloat();
                }
                if(in.read()!=-1)throw new IOException("Extra tray data");
            }catch(IOException e){throw new IllegalStateException("Westwind tray geometry",e);}
        }
    }
}
