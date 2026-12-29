package galley;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.EnumSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Vehicle-local cooking stations. The caller retains the client block entity between updates
 * so Cookery's stir-fry motion, soup visuals and chopping models can keep their own caches. */
public final class CounterView {
    private CounterView() {}
    private static final int OVERLAY=OverlayTexture.NO_OVERLAY;

    public static void draw(RenderLevelStageEvent event, PickupTruckEntity truck,
                            BlockEntity tool, ItemStack food, boolean ready) {
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null || truck.level()!=mc.level || truck.isRemoved() || truck.isInvisible())return;
        if(tool!=null&&!Utensils.installed(tool))return; // The tea stand is empty until the player mounts a kettle.
        float f=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        // Vettura takes forward, right, up. Local block coordinates point right, up, back.
        Kitchen.Hob station=Kitchen.hob(truck);
        Vec3 p=station.base;
        Vec3 hob=truck.framePoint(-p.z,p.x,p.y,f);
        Vec3 right=truck.framePoint(-p.z,p.x+1,p.y,f).subtract(hob);
        Vec3 up=truck.framePoint(-p.z,p.x,p.y+1,f).subtract(hob);
        Vec3 back=truck.framePoint(-p.z-1,p.x,p.y,f).subtract(hob);
        PoseStack pose=atHob(event.getPoseStack().last(),hob.subtract(event.getCamera().getPosition()),right,up,back);
        if(station==Kitchen.Hob.FRONT){
            // Turn handles into the aisle (+Z) and keep the cookware clear of the upright lid.
            pose.mulPose(Axis.YP.rotationDegrees(90));
            pose.scale(.84f,.84f,.84f);
        }
        int light=LevelRenderer.getLightColor(mc.level,BlockPos.containing(hob));
        // Keep the work light local to the object, including in a dim cabin.
        light=LightTexture.pack(Math.max(6,LightTexture.block(light)),LightTexture.sky(light));
        // Use the same source as the normal block-entity pass immediately after AFTER_ENTITIES.
        // LevelRenderer flushes it, without interrupting a neighbouring mod's batches here.
        var buffers=mc.renderBuffers().bufferSource();
        if(tool==null)grill(mc,pose,buffers,light,food,ready);
        else cookware(mc,pose,buffers,light,tool,f);
    }

    static PoseStack atHob(PoseStack.Pose base, Vec3 offset, Vec3 x, Vec3 y, Vec3 z) {
        Matrix3f axes=new Matrix3f((float)x.x,(float)x.y,(float)x.z,
                                     (float)y.x,(float)y.y,(float)y.z,
                                     (float)z.x,(float)z.y,(float)z.z);
        PoseStack pose=new PoseStack();
        pose.last().pose().set(base.pose()).translate((float)offset.x,(float)offset.y,(float)offset.z)
            .mul(new Matrix4f(axes));
        pose.last().normal().set(base.normal()).mul(axes);
        return pose;
    }

    static void place(PoseStack pose, String block, Direction facing) {
        // At 1:1 a pot would be wider than the entire counter. The single-tier bamboo
        // steamer with its lid has only 0.313 blocks of clearance under the spice rail.
        float scale=switch(block){
            case "stockpot" -> .493f;
            case "steamer" -> .417f;
            case "teapot" -> .478f;
            case "chopping_board" -> .609f;
            default -> .615f;
        };
        int rotation=(facing.get2DDataValue()-Direction.WEST.get2DDataValue())*90;
        if(rotation!=0)pose.mulPose(Axis.YP.rotationDegrees(rotation));
        pose.scale(scale,scale,scale);
        pose.translate(-.5,0,-.5);
    }

    private static void cookware(Minecraft mc,PoseStack pose,MultiBufferSource buffers,
                                 int light,BlockEntity tool,float partial) {
        var state=tool.getBlockState();
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        place(pose,id.getPath(),state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(Direction.WEST));
        mc.getBlockRenderer().renderSingleBlock(state,pose,buffers,light,OVERLAY,ModelData.EMPTY,null);
        // Don't cull against the virtual block's position. Its visible position is on the truck.
        var renderer=mc.getBlockEntityRenderDispatcher().getRenderer(tool);
        if(renderer!=null&&tool.hasLevel())renderer.render(tool,partial,pose,buffers,light,OVERLAY);
    }

    private static void grill(Minecraft mc,PoseStack pose,MultiBufferSource buffers,
                              int light,ItemStack food,boolean ready) {
        boolean loaded=food!=null&&!food.isEmpty();
        var vertices=buffers.getBuffer(RenderType.entityCutoutNoCull(Grate.WHITE));
        if(loaded&&!ready)Grate.HEAT.compile(pose.last(),vertices,LightTexture.FULL_BRIGHT,OVERLAY,0xffda5921);
        for(var rail:Grate.RAILS)rail.compile(pose.last(),vertices,light,OVERLAY,0xff343739);
        for(var rod:Grate.RODS)rod.compile(pose.last(),vertices,light,OVERLAY,0xff83817a);
        Grate.HANDLE.compile(pose.last(),vertices,light,OVERLAY,0xff85492f);
        if(!loaded)return;
        var items=mc.getItemRenderer();
        var model=items.getModel(food,mc.level,null,0);
        pose.mulPose(Axis.YP.rotationDegrees(-19));
        if(model.isGui3d()){
            pose.translate(0,.176,0);
            pose.scale(.264f,.264f,.264f);
        }else{
            pose.translate(0,.059,0);
            pose.mulPose(Axis.XN.rotationDegrees(90));
            pose.scale(.406f,.406f,.406f);
        }
        items.render(food,ItemDisplayContext.FIXED,false,pose,buffers,light,OVERLAY,model);
    }

    private static final class Grate {
        static final ResourceLocation WHITE=ResourceLocation.withDefaultNamespace("textures/misc/white.png");
        static final ModelPart.Cube HEAT=box(-.134f,.002f,-.138f,.268f,.004f,.276f);
        static final ModelPart.Cube HANDLE=box(-.295f,.025f,-.063f,.045f,.04f,.126f);
        static final ModelPart.Cube[] RAILS={
            box(-.215f,.002f,-.216f,.43f,.040f,.023f),
            box(-.215f,.002f,.193f,.43f,.040f,.023f),
            box(-.215f,.002f,-.193f,.022f,.040f,.386f),
            box(.193f,.002f,-.193f,.022f,.040f,.386f),
            box(-.267f,.024f,-.056f,.062f,.023f,.016f),
            box(-.267f,.024f,.040f,.062f,.023f,.016f)
        };
        static final ModelPart.Cube[] RODS=new ModelPart.Cube[9];
        static {
            for(int n=0;n<RODS.length;n++){
                RODS[n]=box(-.194f,.026f,(n-4)*.043f-.008f,.388f,.015f,.016f);
            }
        }
        static ModelPart.Cube box(float x,float y,float z,float w,float h,float d){
            return new ModelPart.Cube(0,0,x*16,y*16,z*16,w*16,h*16,d*16,0,0,0,false,64,64,
                                      EnumSet.allOf(Direction.class));
        }
    }
}
