package sandline;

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
import static sandline.Couplings.*;

public final class Hitch {
    public static final String ID="pinecamp_hitch";
    private static final String TAG="sandline:mate";
    private static final Set<PickupTruckEntity> trailers=Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<ServerPlayer,Long> recent=new WeakHashMap<>();
    private static final Map<PickupTruckEntity,Integer> arrivals=new IdentityHashMap<>();

    /** Vettura owns acceptance and movement of the driven truck. If several
     * poses have already been applied within one server tick, let the other
     * half of a long combination take its missing physical steps. Each such
     * step follows a real cab update, uses normal terrain and collision
     * physics, and keeps one step for the ordinary server tick. */
    public static void drivePose(PickupTruckEntity cab){
        if(!Postline.cab(cab)||!(cab.level() instanceof ServerLevel level)
                ||!(cab.getControllingPassenger() instanceof ServerPlayer))return;
        var id=mate(cab);
        if(id==null||!(level.getEntity(id) instanceof PickupTruckEntity pod)
                ||!sharesPin(cab,pod)||!( (Object)pod instanceof TowStep follower))return;
        int count=arrivals.merge(pod,1,Integer::sum);
        if(count<2||count>24||pod.isRemoved()||pod.devPhysics()==null)return;
        var motion=cab.devPhysics();
        if(motion==null)return;
        double speed=Math.hypot(motion.v.x,motion.v.z);
        if(!(speed>1.5&&speed<41))return;
        Vec3 diff=end(cab).subtract(end(pod));
        // A second update after a stalled frame can just close a small gap.
        // Avoid simulating twice in that case or if the assembly is blocked.
        double step=speed*com.antaurora.vettura.vehicle.physics.VehiclePhysics.TICK;
        double forward=(diff.x*motion.v.x+diff.z*motion.v.z)/speed;
        if(forward<1.54*step+.065||forward>step+3.95)return;
        constrain(cab,pod,true);
        if(paired(cab,pod))follower.postline$advance();
    }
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
    // Client receives only a link between already tracked entities. Position
    // and orientation come from the same interpolated frame as the models.
    static volatile Consumer<Link> receive=msg->{};
    static volatile java.util.function.BiPredicate<PickupTruckEntity,PickupTruckEntity> frontLink=(a,b)->false;

    // Vettura may simulate the two halves one or more frames apart. The
    // overlapping hitch area must not let the kingpin propel the cab. Match
    // the actual two members, not a vehicle type or any nearby truck.
    public static boolean sharesPin(PickupTruckEntity a,PickupTruckEntity b){
        if(a==b||a.level()!=b.level()||a.isRemoved()||b.isRemoved())return false;
        var d=Postline.find(a);
        if(d==null)return false;
        boolean front=d.cab().equals(a.vehicleType().id);
        var cab=front?a:b;
        var pod=front?b:a;
        if(!Postline.cab(cab)||!Postline.box(pod))return false;
        if(!(cab.level().isClientSide()?frontLink.test(cab,pod):paired(cab,pod)))return false;
        return compatible(cab,pod);
    }
    public static boolean isArticulated(PickupTruckEntity t){return Postline.semi(t);}
    record Link(int trailer,int car) implements CustomPacketPayload {
        static final Type<Link> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(ID,"towbar"));
        static final StreamCodec<RegistryFriendlyByteBuf,Link> CODEC=StreamCodec.of(
            (buf,m)->{buf.writeVarInt(m.trailer);buf.writeVarInt(m.car);},
            buf->new Link(buf.readVarInt(),buf.readVarInt()));
        @Override public Type<Link> type(){return TYPE;}
    }
    private static void register(RegisterPayloadHandlersEvent e){
        var reg=e.registrar("2").executesOn(HandlerThread.MAIN);
        reg.playToServer(Toggle.TYPE,Toggle.CODEC,(msg,c)->{if(c.player() instanceof ServerPlayer p)press(p,msg.create);});
        reg.playToClient(Link.TYPE,Link.CODEC,(msg,c)->receive.accept(msg));
    }
    private static void sync(PickupTruckEntity pod,PickupTruckEntity car){
        if(pod.level() instanceof ServerLevel l && (caravan(pod)||Postline.box(pod)))
            PacketDistributor.sendToPlayersNear(l,null,pod.getX(),pod.getY(),pod.getZ(),96,
                    new Link(pod.getId(),car==null?0:car.getId()));
    }
    static double pin(PickupTruckEntity t){return socket(t).forward();}
    public static Vec3 end(PickupTruckEntity t){
        var s=socket(t);
        return t.point(s.forward(),0,s.up());
    }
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
            if(t.isRemoved()||pin(t)==0)continue;
            if(inCabin(t,p))return null;
            Vec3 h=end(t),ray=h.subtract(eyes);
            double d=ray.dot(aim);
            boolean post=Postline.semi(t);
            // A semitrailer overlaps its tractor. Allow either side of the
            // pin, including the grip at the lateral edge of the fifth wheel.
            if(d<.1||ray.length()>5.1||(!post&&ray.dot(forward(t))*Math.signum(pin(t))>.44))continue;
            double offset=ray.subtract(aim.scale(d)).length();
            if(offset>(post?.94:.68)||offset>d*.72||offset+d*.066>=best||!visible(p,eyes,h))continue;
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
        arrivals.remove(pod);
        truck.getPersistentData().putUUID(TAG,pod.getUUID());
        pod.getPersistentData().putUUID(TAG,truck.getUUID());
        trailers.add(pod);
        sync(pod,truck);
        truck.level().playSound(null,truck.blockPosition(),SoundEvents.CHAIN_PLACE,SoundSource.BLOCKS,.92f,.71f);
    }
    private static void clear(PickupTruckEntity a,PickupTruckEntity b){
        arrivals.remove(a);arrivals.remove(b);
        if(pin(a)>0)sync(a,null);
        else if(b!=null&&pin(b)>0)sync(b,null);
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
        if(first==null){notice(p,"请瞄准后保险杠中央、挂车牵引环或半挂鞍座");return;}
        String why=check(p,first);
        if(why!=null){notice(p,why);return;}
        if(mate(first)!=null){
            if(create){notice(p,"已经挂接，松开潜行键再操作即可摘挂");return;}
            if(p.serverLevel().getEntity(mate(first)) instanceof PickupTruckEntity other&&paired(first,other)){
                why=check(p,other);
                if(why!=null){notice(p,why);return;}
                separate(first,other,"已摘挂");
            }else clear(first,null);
            notice(p,"已摘挂，物品留在挂车内");return;
        }
        if(create&&pin(first)<0&&p.isCreative()){create(p,first);return;}
        double min=3.55;PickupTruckEntity second=null;boolean wrongClass=false;
        for(var e:p.level().getEntitiesOfClass(PickupTruckEntity.class,p.getBoundingBox().inflate(16))){
            if(pin(e)*pin(first)>=0||e.isRemoved())continue;
            double dist=end(e).distanceTo(end(first));
            if(dist>=min)continue;
            if(!(pin(first)<0?compatible(first,e):compatible(e,first))){wrongClass=true;continue;}
            min=dist;second=e;
        }
        if(second==null&&Postline.semi(first)){
            notice(p,wrongClass?"半挂车需用专用鞍座，美式长挂车需用长头牵引车":"倒车对准厢底的牵引销，让它离鞍座中心不超过 3 格");return;
        }
        if(second==null){notice(p,wrongClass?"此挂车需要匹配的牵引车，集装箱用沙海重卡或 MAN，河湾小挂车用河湾车辆":"让车尾和牵引环相对，距离保持在 3 格内");return;}
        why=check(p,second);
        if(why!=null){notice(p,why);return;}
        if(mate(second)!=null){notice(p,"另一端已被占用，请先摘挂");return;}
        var truck=pin(first)<0?first:second;
        var pod=pin(first)>0?first:second;
        Vec3 a=end(truck),b=end(pod),f=forward(truck),g=forward(pod),r=a.subtract(b);
        boolean post=Postline.box(pod);
        if(f.dot(g)<(post?.92:.83)||r.dot(f)<(post?-.084:-.19)||Math.abs(r.y)>.58||r.subtract(f.scale(r.dot(f))).horizontalDistance()>1.2){
            notice(p,post?"请把挂车前端的牵引销对准车头鞍座，在平地上挂接":"请将车尾对准牵引环，尽量停在同一平面");return;
        }
        if(!visible(p,a,b)){notice(p,"牵引装置之间有障碍物");return;}
        if(post&&occupied(pod)){notice(p,"请先让乘员离开半挂车和尾部踏板");return;}
        if(caravan(pod)&&occupied(pod)){notice(p,"请让同伴离开拖挂房车后再挂接");return;}
        if(min>.44){
            for(var player:p.level().players()){
                if(player.isSpectator())continue;
                double[] loc=pod.local(player.position());
                if(Riverbend.small(pod)?Riverbend.between(pod,loc,min):Math.abs(loc[1])<1.47&&loc[0]>-rear(pod)-.1&&loc[0]<(post?Postline.find(pod).length()+.04:pin(pod)+.14)+min&&loc[2]>-.5&&loc[2]<(caravan(pod)?3:4.15)){
                    notice(p,"请离开车厢和两车中间，站到牵引杆侧面");return;
                }
            }
        }
        if(pod.openBits()!=0){notice(p,caravan(pod)?"请关好拖挂房车的车门、舱盖和橱柜":"请先关好挂车舱门");return;}
        join(truck,pod);notice(p,post?"鞍座已锁止。等牵引销就位后起步，支腿和踏板会自动收起":"已连接挂车，请等牵引环收紧再起步");
    }
    // A creative-only placement aid. Leave ordinary spawner placement and survival coupling independent.
    private static void create(ServerPlayer p,PickupTruckEntity tractor){
        ServerLevel l=p.serverLevel();
        var id=quickModel(p,tractor);
        boolean container=PET.equals(id);
        boolean post=Postline.cab(tractor);
        var bar=Riverbend.forTrailer(id);
        if(!VetturaApi.models().contains(id)){
            notice(p,post?"未找到配套半挂车，请检查对应车包":bar!=null?"缺少河湾公路篇挂车包":container?"缺少沙海联运挂车包":"缺少海岸旅居拖挂房车包");return;
        }
        var pod=VetturaEntities.VEHICLE.get().create(l);
        if(pod==null)return;
        pod.setVehicleType(VehicleType.byId(id));
        Vec3 f=forward(tractor),h=end(tractor);
        // Measure height from ground, not from a high recovery eye.
        Vec3 pos=new Vec3(h.x,tractor.point(0,0,0).y,h.z).subtract(f.scale(pin(pod)));
        if(Math.abs(tractor.point(-5,0,0).y-tractor.point(5,0,0).y)>.39){
            notice(p,"请找一片平坦地面再生成挂车");return;
        }
        double tail=rear(pod);
        // Cover the body, its steps, spare tyre, propane tank and the drawbar.
        double endZ=post?Postline.find(id).length()+.12:container?3.96:pin(pod)-.20;
        for(double z=container?-4.36:-tail+.05;z<endZ+.19;z+=.40){
            Vec3 c=pos.add(f.scale(z));
            double w=post?(z<-Postline.find(id).length()-.22?.756:1.35):bar!=null?(z>tail+.06?.39:bar.width()+.08):container?(z< -3.8?.78:z>3.72?.61:1.40):(z>tail+.20?.64:z>.17&&z<1.66?1.54:1.32);
            double x=Math.abs(f.z)*w+Math.abs(f.x)*.22,d=Math.abs(f.x)*w+Math.abs(f.z)*.22;
            AABB area=new AABB(c.x-x,pos.y+.07,c.z-d,c.x+x,pos.y+(post?4.23:bar!=null?bar.height()+.20:container?4.19:3.01),c.z+d);
            if(!l.getWorldBorder().isWithinBounds(area)||!l.hasChunksAt(net.minecraft.core.BlockPos.containing(area.minX,area.minY,area.minZ),
                net.minecraft.core.BlockPos.containing(area.maxX,area.maxY,area.maxZ))){
                notice(p,"挂车位置超出世界边界或区块尚未加载");return;
            }
            if(l.getBlockCollisions(null,area).iterator().hasNext()){
                notice(p,"车尾请留出 "+(post?"15 格长、4 格宽、5 格高":bar!=null?"5 格长、3 格宽、2 格高":container?"11 格长、4 格宽、5 格高":"8 格长、4 格宽、4 格高")+"的空地");return;
            }
            // NeoForge enumerates a multipart vehicle's interaction boxes
            // separately. Its own bumper extends over the socket on some cars.
            var blockers=l.getEntities(tractor,area,e->e.isAlive()&&!e.isSpectator()
                &&!(e instanceof net.minecraft.world.entity.item.ItemEntity)
                &&!(e instanceof net.neoforged.neoforge.entity.PartEntity<?> part&&part.getParent()==tractor));
            if(!blockers.isEmpty()){
                notice(p,"车尾有"+blockers.getFirst().getName().getString()+"挡住挂车，请移到侧面");return;
            }
        }
        for(var row:pod.spec().axles)for(int side=-1;side<=1;side+=2){
            double x=row.wheels==1?0:side*row.halfTrack;
            Vec3 axle=pos.subtract(f.scale(row.z)).add(f.z*x,0,-f.x*x);
            if(!l.getBlockCollisions(null,new AABB(axle.add(-.09,-.47,-.09),axle.add(.09,.075,.09))).iterator().hasNext()){
                notice(p,"挂车轮下需要平地");return;
            }
            if(row.wheels==1)break;
        }
        pod.moveTo(pos.x,pos.y+.09,pos.z,(float)Math.toDegrees(Math.atan2(-f.x,f.z)),0);
        if(post||container||bar!=null)pod.setPaint(tractor.paint(),tractor.secondPaint());
        else{
            var paint=pod.vehicleType().paints.getFirst();
            pod.setPaint(paint.main(),paint.second());
        }
        if(!l.addFreshEntity(pod))return;
        var v=VetturaApi.vehicle(pod).orElseThrow();
        v.setOwner(p.getUUID());v.setLocked(false);v.setFuel(0);
        v.giveKey(p);
        join(tractor,pod);
        notice(p,"已生成"+title(id)+"并挂接");
    }
    @SubscribeEvent public static void board(EntityMountEvent e){
        if(e.isMounting()&&e.getEntityBeingMounted() instanceof PickupTruckEntity t&&(pin(t)>0||Riverbend.debris(t))){
            e.setCanceled(true);
            if(e.getEntityMounting() instanceof ServerPlayer p)notice(p,Riverbend.debris(t)?"这是一辆无法驾驶的残骸":caravan(t)?"无动力拖挂房车，请停车后从侧门进入":"无动力挂车，请从厢门或车侧储物柜装卸");
        }
    }
    @SubscribeEvent public static void load(EntityJoinLevelEvent e){
        if(!e.getLevel().isClientSide()&&e.getEntity() instanceof PickupTruckEntity t&&(pin(t)>0||Riverbend.debris(t)))trailers.add(t);
    }
    @SubscribeEvent public static void unload(EntityLeaveLevelEvent e){
        if(e.getLevel() instanceof ServerLevel l&&e.getEntity() instanceof PickupTruckEntity t){
            trailers.remove(t);arrivals.remove(t);
            var why=t.getRemovalReason();
            if(mate(t)!=null&&why!=null&&why.shouldDestroy()&&l.getEntity(mate(t)) instanceof PickupTruckEntity b)clear(t,b);
        }
    }
    @SubscribeEvent public static void close(ServerStoppedEvent e){trailers.clear();recent.clear();arrivals.clear();}
    @SubscribeEvent public static void tick(ServerTickEvent.Pre e){
        for(var pod:trailers){
            if(pod.isRemoved()||!(pod.level() instanceof ServerLevel level))continue;
            if(Riverbend.debris(pod)){if(pod.fuel()>0)pod.setFuel(0);continue;}
            if(pin(pod)<=0)continue;
            if(pod.fuel()>0)pod.setFuel(0);
            UUID id=mate(pod);
            if(id==null||!(level.getEntity(id) instanceof PickupTruckEntity tractor))continue;
            if(!compatible(tractor,pod)||!paired(tractor,pod)){clear(pod,null);continue;}
            if((caravan(pod)||Postline.box(pod))&&level.getGameTime()%10==0)sync(pod,tractor);
            pull(tractor,pod);
        }
        arrivals.clear();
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
    // Keep the two-parameter extension point for existing Westwind trailers.
    private static void pull(PickupTruckEntity tractor,PickupTruckEntity pod){
        constrain(tractor,pod,false);
    }
    private static boolean aboardTrailer(PickupTruckEntity tractor,PickupTruckEntity pod){
        if(!pod.getPassengers().isEmpty())return true;
        // During a burst of accepted poses the cab advances before its
        // riders are placed. A seated cab rider's old location may now be
        // inside the bounds of the trailer. Everyone else still counts.
        for(Player p:pod.level().players()){
            if(p.getVehicle()!=tractor&&inside(pod,p))return true;
        }
        return false;
    }
    private static void constrain(PickupTruckEntity tractor,PickupTruckEntity pod,boolean catchingUp){
        var a=tractor.devPhysics();var b=pod.devPhysics();
        if(a==null||b==null||tractor.isRemoved())return;
        Vec3 ta=end(tractor),tb=end(pod),err=ta.subtract(tb);
        Vec3 f=forward(tractor),u=forward(pod),normal=new Vec3(u.z,0,-u.x);
        double miss=err.horizontalDistance(),align=f.dot(u);
        boolean camper=caravan(pod),post=Postline.box(pod);
        boolean driving=post&&tractor.getControllingPassenger() instanceof ServerPlayer;
        double vx=a.v.x+a.w.y*(ta.z-a.com.z)-a.w.z*(ta.y-a.com.y);
        double vz=a.v.z+a.w.x*(ta.y-a.com.y)-a.w.y*(ta.x-a.com.x);
        double speed=Math.hypot(vx,vz);
        double towSpeed=speed;
        if(driving&&!arrivals.containsKey(pod)){
            // The driver has not advanced. Track the most recent known
            // contact point without continuing through a stationary truck.
            vx=0;vz=0;speed=0;
        }
        // Compare positions in the same frame. Only subtract a normal step,
        // never credit a parking impact with extremely high velocities.
        if(driving){
            double dt=com.antaurora.vettura.vehicle.physics.VehiclePhysics.TICK;
            double step=Math.min(dt,1.84/Math.max(speed,.001));
            err=err.subtract(step*vx,0,step*vz);
            miss=err.horizontalDistance();
        }
        // At 50 degrees the camper nose / spare reaches the bumper plane.
        if(!Double.isFinite(miss+align)||miss>3.95||Math.abs(err.y)>1.65||align<(post?.235:camper?.65:.39)||tractor.tipped()||pod.tipped()){
            separate(tractor,pod,"挂车受阻或折角过大，已自动摘挂");return;
        }
        if(catchingUp){
            double dt=com.antaurora.vettura.vehicle.physics.VehiclePhysics.TICK;
            err=err.subtract(dt*vx,0,dt*vz);
            miss=err.horizontalDistance();
        }
        if(post&&a.v.lengthSquared()>.25&&(pod.openBits()!=0||aboardTrailer(tractor,pod))){
            separate(tractor,pod,"半挂车有人或舱门未关，已自动摘挂");return;
        }
        if(camper&&a.v.lengthSquared()>.16&&(pod.openBits()!=0||occupied(pod))){
            separate(tractor,pod,"拖挂房车内有人或车门未关，已自动摘挂");return;
        }
        if(post){
            // The kingpin rests directly on the tractor's fifth wheel. Correct
            // nose pitch about the bogie while leaving suspension travel free.
            double reach=(tb.x-b.com.x)*u.x+(tb.z-b.com.z)*u.z;
            double vy=a.v.y+a.w.z*(ta.x-a.com.x)-a.w.x*(ta.z-a.com.z);
            double nose=b.v.y+b.w.z*(tb.x-b.com.x)-b.w.x*(tb.z-b.com.z);
            double dq=Math.clamp((nose-vy-10*err.y)/Math.max(1.7,reach),-.59,.59);
            if(Math.abs(dq)>.008){
                b.wake();
                b.w.x+=dq*normal.x*.86;b.w.z+=dq*normal.z*.86;
            }
        }
        if(miss<.044&&Math.hypot(vx,vz)<.025&&Math.hypot(b.v.x,b.v.z)<.045)return;
        // Smooth successive packet bursts without giving the trailer a
        // large speed spike. Parking and the older drawbars retain their
        // original correction and acceleration limits.
        double correction=driving?Math.max(2.1,(err.x*vx+err.z*vz>=0?.30:.90)*speed):2.1;
        double k=Math.min(driving?15:10,correction/Math.max(.001,miss));
        double x=vx+err.x*k,z=vz+err.z*k;
        double longitudinal=u.x*x+u.z*z;
        // Follow the actual axle rather than the centre of the living space.
        var spec=pod.spec();
        double base=post?pin(pod)+Postline.find(pod).axle():Riverbend.small(pod)?pin(pod)+.24:camper?pin(pod)+spec.axles[spec.axles.length-1].z:7.26;
        double rate=Math.clamp((normal.x*x+normal.z*z)/base,-1.23,1.23);
        double lever=(tb.x-b.com.x)*u.x+(tb.z-b.com.z)*u.z;
        double dx=x-rate*lever*normal.x-b.v.x,dz=z-rate*lever*normal.z-b.v.z;
        double adjustment=driving?Math.max(1.23,Math.max(.78*towSpeed,Math.min(.93*towSpeed,15*miss))):1.23;
        double step=Math.min(1,adjustment/Math.max(.001,Math.hypot(dx,dz)));
        b.wake();
        if(driving&&(Object)pod instanceof TowStep follow){
            follow.postline$drawbar(dx*step,dz*step);
        }
        b.v.x+=dx*step;b.v.z+=dz*step;
        b.w.y=rate;
        for(int i=0;i<b.spinRate.length;i++){
            double radius=i<spec.wheelRadius.length?spec.wheelRadius[i]:spec.radius;
            b.spinRate[i]=longitudinal/(radius>.01?radius:spec.radius);
        }
        // Apply drag at the hitch when stretching, but don't push a parked truck during initial coupling.
        double tension=err.dot(f);
        if(!catchingUp&&a.v.lengthSquared()>.18&&tension>.034&&a.v.x*f.x+a.v.z*f.z>0){
            double effort=post?Math.min(4600,(tension-.034)*9240):Riverbend.small(pod)?Math.min(1090,(tension-.034)*3750):Math.min(3700, (tension-.034)*7100)*(camper?spec.mass/5850.:1);
            a.shove(ta.x,ta.y,ta.z,-effort*f.x,0,-effort*f.z);
        }
    }
}
