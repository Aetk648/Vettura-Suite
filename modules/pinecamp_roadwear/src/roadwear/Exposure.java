package roadwear;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vettura.vehicle.physics.VehicleSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import static roadwear.Weathering.*;

/** World sampling stays on the server thread. No chunk loading, world edits or
 * dependency on the client's locally predicted suspension/contact booleans. */
final class Exposure {
    private static final TagKey<Block> MUD_TAG=tag("mud"), SNOW_TAG=tag("snow"), SOIL_TAG=tag("soft_soil");
    private static TagKey<Block> tag(String path){
        return TagKey.create(Registries.BLOCK,ResourceLocation.fromNamespaceAndPath(Roadwear.ID,path));
    }
    private final Input input=new Input();
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private final Vec3[] wheel=new Vec3[MAX_WHEELS];
    private VehicleSpec spec;
    private double front=-1,back=1,half=.6,sampleY=1.2;
    private int quiet;

    private void sizes(PickupTruckEntity t){
        spec=t.spec();
        front=-.1;back=.1;half=.25;sampleY=.65;
        for(var b:t.layout().body){
            front=Math.min(front,-b.f1());back=Math.max(back,-b.f0());
            half=Math.max(half,Math.max(Math.abs(b.r0()),Math.abs(b.r1())));
            sampleY=Math.max(sampleY,b.y1()*.58);
        }
        input.count=Math.min(spec.wheels,MAX_WHEELS);
        double lo=Double.MAX_VALUE,hi=-Double.MAX_VALUE;
        for(int i=0;i<input.count;i++){
            lo=Math.min(lo,spec.hubZ[i]);hi=Math.max(hi,spec.hubZ[i]);
        }
        for(int i=0;i<input.count;i++){
            boolean rear=hi-lo<.2 ? spec.hubZ[i]>(front+back)*.5 : spec.hubZ[i]>(lo+hi)*.5;
            input.zone[i]=(rear?2:0)+(spec.hubX[i]>0?1:0);
            input.centre[i]=Math.abs(spec.hubX[i])<.075;
        }
    }
    private void sky(ServerLevel world,int z,Vec3 at,int rain,boolean maySettle){
        input.cold[z]=true;input.climateRain[z]=input.climateSnow[z]=0;
        pos.set(at.x,at.y,at.z);
        if(!world.hasChunkAt(pos))return;
        var biome=world.getBiome(pos).value();
        input.cold[z]=biome.coldEnoughToSnow(pos);
        if(rain<=0 || world.getHeight(Heightmap.Types.MOTION_BLOCKING,pos.getX(),pos.getZ())>pos.getY()
                || !world.canSeeSky(pos))return;
        Biome.Precipitation kind=biome.getPrecipitationAt(pos);
        if(kind==Biome.Precipitation.RAIN)input.climateRain[z]=rain;
        if(kind==Biome.Precipitation.SNOW && maySettle)input.climateSnow[z]=rain;
    }

    /** Contact is the actual column at each hub. Thin snow sits above a
     * neighbouring solid face, mud sinks 1/8, and powder snow can be deep. */
    private int contact(ServerLevel world,double x,double y,double z,boolean wet){
        pos.set(x,y,z);
        if(!world.hasChunkAt(pos))return AIR;
        int first=Mth.floor(y+.24),last=Mth.floor(y-.30);
        for(int by=first;by>=last-1;by--){
            pos.setY(by);
            var state=world.getBlockState(pos);
            if(state.isAir())continue;
            if(state.is(BlockTags.SNOW) || state.is(Blocks.POWDER_SNOW) || state.is(SNOW_TAG)){
                double h=state.is(Blocks.SNOW)?state.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS)/8.0:1;
                if(y>=by-.24 && y<=by+h+.24)return POWDER;
            }
            var shape=state.getCollisionShape(world,pos);
            double surface=shape.isEmpty()?0:shape.max(net.minecraft.core.Direction.Axis.Y);
            var fluid=state.getFluidState();
            if(fluid.is(FluidTags.WATER) && surface<.99 &&
                    y<by+fluid.getHeight(world,pos)+.08 && y>=by-.25)return WATER;
            if(surface<=0 || y>by+surface+.28 || y<by+surface-.38)continue;
            if(state.is(Blocks.MUD) || state.is(Blocks.MUDDY_MANGROVE_ROOTS) || state.is(MUD_TAG))return MIRE;
            if(state.is(Blocks.FARMLAND)&&state.getValue(net.minecraft.world.level.block.FarmBlock.MOISTURE)>0)return SOFT;
            if(wet && (state.is(BlockTags.DIRT) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND)
                    || state.is(Blocks.CLAY) || state.is(Blocks.PACKED_MUD) || state.is(SOIL_TAG)))return SOFT;
            return ROAD;
        }
        return AIR;
    }

    private void road(ServerLevel world,PickupTruckEntity t,double dx,double dy,double dz){
        for(int i=0;i<input.count;i++){
            if(wheel[i]==null){input.ground[i]=AIR;continue;}
            Vec3 h=wheel[i];
            boolean rain=input.climateRain[input.zone[i]]>0;
            double x=h.x-dx,y=h.y-dy,z=h.z-dz;
            double gap=spec.axles[spec.axleOf[i]].dualGap;
            if(gap>0){
                var shift=t.point(0,gap*.5,0).subtract(t.position());
                int a=contact(world,x+shift.x,y+shift.y,z+shift.z,rain);
                int b=contact(world,x-shift.x,y-shift.y,z-shift.z,rain);
                input.ground[i]=a<=ROAD?Math.max(a,b):a;
            }else input.ground[i]=contact(world,x,y,z,rain);
        }
    }

    boolean tick(Entity e,Weathering w,int ticks,boolean rolling,double dx,double dy,double dz,boolean hasFinish){
        var world=(ServerLevel)e.level();
        int rain=world.isRaining()?Math.round(100*world.getRainLevel(1f)):0;
        if(!rolling && w.spray()==0 && !w.washing()){
            if(w.clear() && rain==0){quiet=0;return false;}
            quiet+=ticks;
            if(quiet<20)return false;
            ticks=quiet;
        }
        quiet=0;
        double travel=Math.sqrt(dx*dx+dz*dz);
        input.speed=rolling?Math.clamp((int)Math.round(18+travel*20/ticks*10.5),18,100):0;
        if(e instanceof PickupTruckEntity t){
            if(spec!=t.spec())sizes(t);
            for(int z=0;z<4;z++){
                Vec3 patch=t.point(-(z<2?front:back)*.57,(z%2==0?-1:1)*half*.65,sampleY);
                sky(world,z,patch,rain,true);
            }
            for(int i=0;i<input.count;i++){
                input.ground[i]=AIR;
                if(!rolling || (i<4 && t.damage().lostWheel(i))){wheel[i]=null;continue;}
                double radius=spec.wheelRadius[i];
                wheel[i]=t.point(-spec.hubZ[i],spec.hubX[i],radius+t.wheelTravel(i,1)).add(0,-radius,0);
            }
            // A short patch shouldn't disappear between two five-tick samples.
            if(rolling){
                int slices=Math.clamp(Mth.ceil(travel),1,ticks);
                boolean changed=false;
                for(int s=0;s<slices;s++){
                    double f=1-(s+1.0)/slices;
                    road(world,t,dx*f,dy*f,dz*f);
                    changed|=w.step((s+1)*ticks/slices-s*ticks/slices,input,hasFinish);
                }
                return changed;
            }
        }
        return w.step(ticks,input,hasFinish);
    }
}
