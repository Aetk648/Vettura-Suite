package iceworks.hitch;

import com.antaurora.vettura.api.VetturaApi;
import com.antaurora.vettura.registry.VetturaEntities;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vettura.vehicle.VehicleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.*;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.HandlerThread;
import java.util.*;
import java.util.function.Consumer;
import net.neoforged.neoforge.network.PacketDistributor;

public final class Hitch {
    public static final String ID="icefield_works";
    private static final String TAG="icefield:mate";
    private static final ResourceLocation PET=ResourceLocation.parse("icefield:panthercargo");
    private static final ResourceLocation CAT=ResourceLocation.parse("icefield:panther");
    private static final Set<PickupTruckEntity> trailers=Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<ServerPlayer,Long> recent=new WeakHashMap<>();
    public Hitch(IEventBus bus){
        bus.addListener(Hitch::register);
        NeoForge.EVENT_BUS.register(Hitch.class);
    }
    record Toggle(boolean create) implements CustomPacketPayload {
        static final Type<Toggle> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(ID,"hitch"));
        static final StreamCodec<RegistryFriendlyByteBuf,Toggle> CODEC=StreamCodec.of(
            (buf,m)->buf.writeBoolean(m.create),buf->new Toggle(buf.readBoolean()));
        @Override public Type<Toggle> type(){return TYPE;}
    }
    static volatile Consumer<Link> receive=msg->{};
    record Link(int trailer,int car) implements CustomPacketPayload {
        static final Type<Link> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(ID,"towbar"));
        static final StreamCodec<RegistryFriendlyByteBuf,Link> CODEC=StreamCodec.of(
            (buf,m)->{buf.writeVarInt(m.trailer);buf.writeVarInt(m.car);},
            buf->new Link(buf.readVarInt(),buf.readVarInt()));
        @Override public Type<Link> type(){return TYPE;}
    }
    private static void sync(PickupTruckEntity pod,PickupTruckEntity car){
        if(pod.level() instanceof ServerLevel l && pin(pod)>0)
            PacketDistributor.sendToPlayersNear(l,null,pod.getX(),pod.getY(),pod.getZ(),96,
                    new Link(pod.getId(),car==null?0:car.getId()));
    }
    private static void register(RegisterPayloadHandlersEvent e){
        var reg=e.registrar("1").executesOn(HandlerThread.MAIN);
        reg.playToClient(Link.TYPE,Link.CODEC,(msg,ctx)->receive.accept(msg));
        reg.playToServer(Toggle.TYPE,Toggle.CODEC,
            (msg,c)->{if(c.player() instanceof ServerPlayer p)press(p,msg.create);});
    }
    static double pin(PickupTruckEntity t){
        if(t==null||t.vehicleType()==null)return 0;
        var id=t.vehicleType().id;
        return PET.equals(id)?3.85:CAT.equals(id)?-3.83:0;
    }
    public static Vec3 end(PickupTruckEntity t){return t.point(pin(t),0,.902);}
    static Vec3 forward(PickupTruckEntity t){
        return t.point(1,0,0).subtract(t.point(0,0,0)).multiply(1,0,1).normalize();
    }
    private static boolean visible(Player p,Vec3 a,Vec3 b){
        return p.level().clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS;
    }
    static PickupTruckEntity pick(Player p){
        Vec3 eyes=p.getEyePosition(),aim=p.getLookAngle();
        double best=10;PickupTruckEntity hit=null;
        for(var t:p.level().getEntitiesOfClass(PickupTruckEntity.class,p.getBoundingBox().inflate(12))){
            if(pin(t)==0||t.isRemoved())continue;
            Vec3 h=end(t),ray=h.subtract(eyes);
            double d=ray.dot(aim);
            if(d<.1||ray.length()>5.1||ray.dot(forward(t))*Math.signum(pin(t))>.44)continue;
            double offset=ray.subtract(aim.scale(d)).length();
            if(offset>.68||offset>d*.72||offset+d*.066>=best||!visible(p,eyes,h))continue;
            hit=t;best=offset+d*.066;
        }
        return hit;
    }
    static void notice(Player p,String msg){
        if(p!=null&&!p.isRemoved())p.displayClientMessage(Component.literal(msg),true);
    }
    static UUID mate(PickupTruckEntity t){
        var n=t.getPersistentData();return n.hasUUID(TAG)?n.getUUID(TAG):null;
    }
    public static boolean paired(PickupTruckEntity a,PickupTruckEntity b){
        return b.getUUID().equals(mate(a))&&a.getUUID().equals(mate(b));
    }
    private static String check(ServerPlayer p,PickupTruckEntity t){
        var v=VetturaApi.vehicle(t).orElse(null);
        if(v==null||!v.valid()||t.isRemoved()||t.devPhysics()==null||t.level()!=p.level()||pin(t)==0)return "请等待车辆加载";
        if(v.locked())return "请先解锁牵引车和挂车";
        if(v.owner().isPresent()&&!p.isCreative()&&!v.hasAccess(p.getUUID())&&!v.hasKey(p))return "需要车主授权或相应的钥匙";
        if(t.tipped()||v.wrecked())return "请先扶正或修复车辆";
        if(t.devPhysics().v.length()>.29||t.devPhysics().w.length()>.15)return "请先停稳牵引车和挂车";
        if(!t.getPassengers().isEmpty())return "请先让乘员下车";
        return null;
    }
    private static void join(PickupTruckEntity truck,PickupTruckEntity pod){
        truck.getPersistentData().putUUID(TAG,pod.getUUID());
        pod.getPersistentData().putUUID(TAG,truck.getUUID());
        trailers.add(pod);
        sync(pod,truck);
        truck.level().playSound(null,truck.blockPosition(),SoundEvents.CHAIN_PLACE,SoundSource.BLOCKS,.92f,.71f);
    }
    private static void clear(PickupTruckEntity a,PickupTruckEntity b){
        if(pin(a)>0)sync(a,null);else if(pin(b)>0)sync(b,null);
        a.getPersistentData().remove(TAG);
        if(b!=null&&a.getUUID().equals(mate(b)))b.getPersistentData().remove(TAG);
    }
    private static void separate(PickupTruckEntity a,PickupTruckEntity b,String reason){
        clear(a,b);
        a.level().playSound(null,a.blockPosition(),SoundEvents.CHAIN_BREAK,SoundSource.BLOCKS,.77f,.85f);
        if(a.getControllingPassenger() instanceof ServerPlayer driver)notice(driver,reason);
    }
    public static void press(ServerPlayer p,boolean create){
        if(p.isPassenger()||p.isSpectator()||p.isSleeping()||p.isRemoved()||!p.isAlive()||p.containerMenu!=p.inventoryMenu)return;
        long time=p.level().getGameTime();
        if(time-recent.getOrDefault(p,-100L)<6)return;
        recent.put(p,time);
        PickupTruckEntity first=pick(p);
        if(first==null){notice(p,"靠近并瞄准牵引车后钩或挂车前牵引环");return;}
        String why=check(p,first);
        if(why!=null){notice(p,why);return;}
        if(mate(first)!=null){
            if(create){notice(p,"已经挂接，松开潜行键再操作即可摘挂");return;}
            if(p.serverLevel().getEntity(mate(first)) instanceof PickupTruckEntity other&&paired(first,other)){
                why=check(p,other);
                if(why!=null){notice(p,why);return;}
                separate(first,other,"已摘挂");
            }else clear(first,null);
            notice(p,"挂车已分离，货物留在箱内");return;
        }
        if(create&&pin(first)<0&&p.isCreative()){create(p,first);return;}
        double min=3.55;PickupTruckEntity second=null;
        for(var e:p.level().getEntitiesOfClass(PickupTruckEntity.class,p.getBoundingBox().inflate(16))){
            if(pin(e)*pin(first)>=0||e.isRemoved())continue;
            double dist=end(e).distanceTo(end(first));
            if(dist<min){min=dist;second=e;}
        }
        if(second==null){notice(p,"让车尾和牵引环相对，距离保持在 3 格内");return;}
        why=check(p,second);
        if(why!=null){notice(p,why);return;}
        if(mate(second)!=null){notice(p,"另一端已被占用，请先摘挂");return;}
        var truck=pin(first)<0?first:second;
        var pod=pin(first)>0?first:second;
        Vec3 a=end(truck),b=end(pod),f=forward(truck),g=forward(pod),r=a.subtract(b);
        if(f.dot(g)<.83||r.dot(f)<-.19||Math.abs(r.y)>.58||r.subtract(f.scale(r.dot(f))).horizontalDistance()>1.2){
            notice(p,"请将牵引车车尾对准牵引环，尽量停在同一平面");return;
        }
        if(!visible(p,a,b)){notice(p,"牵引装置之间有障碍物");return;}
        if(min>.44){
            for(var player:p.level().players()){
                if(player.isSpectator())continue;
                double[] loc=pod.local(player.position());
                if(Math.abs(loc[1])<1.86&&loc[0]>-4.55&&loc[0]<4.1+min&&loc[2]>-.5&&loc[2]<4.84){
                    notice(p,"请离开车厢和两车中间，站到牵引杆侧面");return;
                }
            }
        }
        if(pod.openBits()!=0){notice(p,"请先关好挂车双门");return;}
        join(truck,pod);notice(p,"已连接挂车，请等牵引环收紧再起步");
    }
    // A creative-only placement aid. Leave ordinary spawner placement and survival coupling independent.
    private static void create(ServerPlayer p,PickupTruckEntity tractor){
        ServerLevel l=p.serverLevel();
        Vec3 f=forward(tractor),h=end(tractor);
        Vec3 pos=h.subtract(f.scale(3.85)).add(0,-.902,0);
        if(Math.abs(tractor.point(-5,0,0).y-tractor.point(5,0,0).y)>.39){
            notice(p,"请找一片平坦地面再生成挂车");return;
        }
        // Check narrow slices, so the empty corners of a diagonal trailer do not occupy the whole lot.
        for(double z=-4.02;z<3.8;z+=.45){
            Vec3 c=pos.add(f.scale(z));double w=z>3.17?.33:1.66;
            double x=Math.abs(f.z)*w+Math.abs(f.x)*.25,d=Math.abs(f.x)*w+Math.abs(f.z)*.25;
            AABB area=new AABB(c.x-x,pos.y+.07,c.z-d,c.x+x,pos.y+4.74,c.z+d);
            if(!l.getWorldBorder().isWithinBounds(area)||!l.hasChunksAt(net.minecraft.core.BlockPos.containing(area.minX,area.minY,area.minZ),
                net.minecraft.core.BlockPos.containing(area.maxX,area.maxY,area.maxZ))||l.getBlockCollisions(null,area).iterator().hasNext()
                ||!l.getEntities(tractor,area,e->e.isAlive()&&!e.isSpectator()&&!(e instanceof net.minecraft.world.entity.item.ItemEntity)).isEmpty()){
                notice(p,"车尾请留出 9 格长、4 格宽、5 格高的空地，人站到侧面");return;
            }
        }
        for(double z:new double[]{1.86,0,-1.86})for(double x:new double[]{1.18,-1.18}){
            Vec3 axle=pos.add(f.scale(z)).add(f.z*x,0,-f.x*x);
            if(!l.getBlockCollisions(null,new AABB(axle.add(-.09,-.47,-.09),axle.add(.09,.075,.09))).iterator().hasNext()){
                notice(p,"挂车轮下需要平地");return;
            }
        }
        if(!VetturaApi.models().contains(PET)){notice(p,"缺少冰原双雄挂车包");return;}
        var pod=VetturaEntities.VEHICLE.get().create(l);
        if(pod==null)return;
        pod.setVehicleType(VehicleType.byId(PET));
        pod.moveTo(pos.x,pos.y+.09,pos.z,(float)Math.toDegrees(Math.atan2(-f.x,f.z)),0);

        if(!l.addFreshEntity(pod))return;
        var v=VetturaApi.vehicle(pod).orElseThrow();
        v.setOwner(p.getUUID());v.setLocked(false);v.setFuel(0);
        v.giveKey(p);
        join(tractor,pod);
        notice(p,"已生成履带集装箱挂车并挂接");
    }
    @SubscribeEvent public static void board(EntityMountEvent e){
        if(e.isMounting()&&e.getEntityBeingMounted() instanceof PickupTruckEntity t&&pin(t)>0){
            e.setCanceled(true);
            if(e.getEntityMounting() instanceof ServerPlayer p)notice(p,"无动力挂车，请从后门进入装卸");
        }
    }
    @SubscribeEvent public static void load(EntityJoinLevelEvent e){
        if(!e.getLevel().isClientSide()&&e.getEntity() instanceof PickupTruckEntity t&&pin(t)>0)trailers.add(t);
    }
    @SubscribeEvent public static void unload(EntityLeaveLevelEvent e){
        if(e.getLevel() instanceof ServerLevel l&&e.getEntity() instanceof PickupTruckEntity t){
            trailers.remove(t);
            var why=t.getRemovalReason();
            if(mate(t)!=null&&why!=null&&why.shouldDestroy()&&l.getEntity(mate(t)) instanceof PickupTruckEntity b)clear(t,b);
        }
    }
    @SubscribeEvent public static void close(ServerStoppedEvent e){trailers.clear();recent.clear();}
    @SubscribeEvent public static void tick(ServerTickEvent.Pre e){
        for(var pod:trailers){
            if(pod.isRemoved()||pin(pod)<=0||!(pod.level() instanceof ServerLevel level))continue;
            if(pod.fuel()>0)pod.setFuel(0);
            UUID id=mate(pod);
            if(id==null||!(level.getEntity(id) instanceof PickupTruckEntity tractor))continue;
            if(pin(tractor)>=0||!paired(tractor,pod)){clear(pod,null);continue;}
            if((pod.tickCount%10)==0)sync(pod,tractor);
            pull(tractor,pod);
        }
    }
    // Propagate the combination lights after Vettura has evaluated each chassis.
    @SubscribeEvent public static void lighting(ServerTickEvent.Post event){
        for(var pod:trailers){
            if(pod.isRemoved()||!(pod.level() instanceof ServerLevel level))continue;
            UUID id=mate(pod);
            int signal=id!=null&&level.getEntity(id) instanceof PickupTruckEntity t&&paired(t,pod)
                ? t.lamps() & 125 : 0;
            if(pod.lamps()!=signal)pod.devLamps(signal);
        }
    }
    // Constrain velocity at the drawbar instead of teleporting either vehicle.
    // Vettura still integrates suspension, obstacles, wheel contacts and roll.
    private static void pull(PickupTruckEntity tractor,PickupTruckEntity pod){
        var a=tractor.devPhysics();var b=pod.devPhysics();
        if(a==null||b==null||tractor.isRemoved())return;
        Vec3 ta=end(tractor),tb=end(pod),err=ta.subtract(tb);
        Vec3 f=forward(tractor),u=forward(pod),normal=new Vec3(u.z,0,-u.x);
        double miss=err.horizontalDistance(),align=f.dot(u);
        if(!Double.isFinite(miss+align)||miss>3.95||Math.abs(err.y)>1.65||align<.735||tractor.tipped()||pod.tipped()){
            separate(tractor,pod,"挂车受阻或折角过大，已自动摘挂");return;
        }
        double vx=a.v.x+a.w.y*(ta.z-a.com.z)-a.w.z*(ta.y-a.com.y);
        double vz=a.v.z+a.w.x*(ta.y-a.com.y)-a.w.y*(ta.x-a.com.x);
        if(miss<.044&&Math.hypot(vx,vz)<.025&&Math.hypot(b.v.x,b.v.z)<.045)return;
        double k=Math.min(10,2.1/Math.max(.001,miss));
        double x=vx+err.x*k,z=vz+err.z*k;
        double longitudinal=u.x*x+u.z*z;
        double rate=Math.clamp((normal.x*x+normal.z*z)/3.85,-1.23,1.23);
        double lever=(tb.x-b.com.x)*u.x+(tb.z-b.com.z)*u.z;
        double dx=x-rate*lever*normal.x-b.v.x,dz=z-rate*lever*normal.z-b.v.z;
        double step=Math.min(1,1.23/Math.max(.001,Math.hypot(dx,dz)));
        b.wake();
        b.v.x+=dx*step;b.v.z+=dz*step;
        b.w.y=rate;
        for(int i=0;i<b.spinRate.length;i++)b.spinRate[i]=longitudinal/pod.spec().radius;
        // Apply drag at the hitch when stretching, but don't push a parked truck during initial coupling.
        double tension=err.dot(f);
        if(a.v.lengthSquared()>.18&&tension>.034&&a.v.x*f.x+a.v.z*f.z>0){
            double effort=Math.min(3700, (tension-.034)*7100);
            a.shove(ta.x,ta.y,ta.z,-effort*f.x,0,-effort*f.z);
        }
    }
}
