package roadwear.client;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Blocks;
import roadwear.Weathering;

/** Brief contact feedback only. Server flags distinguish a tyre still in the
 * mire from one with an old stain. The local particle budget is shared. */
final class Spray {
    private Spray(){}
    static int throwFrom(Minecraft mc,int entity,int surfaces,int remaining){
        if(!(mc.level.getEntity(entity) instanceof PickupTruckEntity t) || t.isInvisible()
                || t.isRemoved() || t.vehicleType()==null || t.distanceToSqr(mc.player)>32*32)return 0;
        double dx=t.getX()-t.xo,dz=t.getZ()-t.zo;
        double speed=Math.hypot(dx,dz);
        if(speed<.012 || speed>5)return 0;
        var rng=t.getRandom();
        var spec=t.spec();
        double chance=Math.clamp(speed*2,.12,.74);
        int sent=0;
        int n=Math.min(spec.wheels,Weathering.MAX_WHEELS);
        int start=n==0?0:rng.nextInt(n);
        for(int j=0;j<n && sent<remaining && sent<4;j++){
            int i=(j+start)%n,kind=(surfaces>>>(2*i))&3;
            if(kind==0 || rng.nextDouble()>chance || i<4 && t.damage().lostWheel(i))continue;
            double radius=spec.wheelRadius[i];
            double side=spec.hubX[i];
            var h=t.point(-spec.hubZ[i],side+Math.copySign(radius*.27,side),radius+t.wheelTravel(i,1));
            double x=h.x-dx/speed*radius*.66,z=h.z-dz/speed*radius*.66;
            boolean snow=kind==2;
            var block=(snow?Blocks.SNOW_BLOCK:Blocks.MUD).defaultBlockState();
            double kick=(snow?.7:.43)*Math.min(1,speed)+.04;
            mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK,block),
                    x,h.y-radius*.71,z, -.11*dx/speed+(rng.nextDouble()-.5)*.24,
                    kick*(.62+.9*rng.nextDouble()),-.11*dz/speed+(rng.nextDouble()-.5)*.24);
            sent++;
        }
        return sent;
    }
}
