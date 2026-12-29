package winch;

import com.antaurora.vettura.api.VetturaApi;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.HandlerThread;
import java.util.*;
import java.util.function.Consumer;
import static winch.Hooks.*;

public final class Winch {
    public static final String ID="pinecamp_winch";
    static final int PRESS=1, REEL=2, RELEASE=3, DROP=4;
    static volatile Consumer<State> receive=s->{};
    record Input(int action) implements CustomPacketPayload {
        static final Type<Input> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(ID,"action"));
        static final StreamCodec<RegistryFriendlyByteBuf,Input> CODEC=StreamCodec.of(
            (b,m)->b.writeByte(m.action),b->new Input(b.readUnsignedByte()));
        @Override public Type<Input> type(){return TYPE;}
    }
    record State(int player,int truck,int target,int stage,double forward,double up) implements CustomPacketPayload {
        static final Type<State> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(ID,"cable"));
        static final StreamCodec<RegistryFriendlyByteBuf,State> CODEC=StreamCodec.of(
            (b,m)->{b.writeVarInt(m.player);b.writeVarInt(m.truck);b.writeVarInt(m.target);
                b.writeByte(m.stage);b.writeDouble(m.forward);b.writeDouble(m.up);},
            b->new State(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readUnsignedByte(),b.readDouble(),b.readDouble()));
        @Override public Type<State> type(){return TYPE;}
    }
    public Winch(IEventBus bus){
        bus.addListener(Winch::register);
        NeoForge.EVENT_BUS.register(Winch.class);
    }
    private static void register(RegisterPayloadHandlersEvent e){
        var r=e.registrar("2").executesOn(HandlerThread.MAIN);
        r.playToServer(Input.TYPE,Input.CODEC,(msg,ctx)->{
            if(!(ctx.player() instanceof ServerPlayer p))return;
            switch(msg.action){
                case PRESS -> press(p);
                case REEL -> hold(p,true);
                case RELEASE -> hold(p,false);
                case DROP -> detach(p);
            }
        });
        r.playToClient(State.TYPE,State.CODEC,(msg,ctx)->receive.accept(msg));
    }
    private static final Map<ServerPlayer,Link> links=new HashMap<>();
    private static final Map<ServerPlayer,Long> last=new WeakHashMap<>();
    private static final class Link {
        final Point source;
        Point target;
        long deadline,signal,warning,lastStart=Long.MIN_VALUE;
        boolean pulling;
        int extended;
        int pullingTicks;
        double best;
        int blocked;
        Link(Point source,long time){this.source=source;deadline=time+1800;}
        void deploy(){
            if(!source.crane())return;
            var truck=source.truck();
            for(String name:List.of("jack_f","jack_m","jack_r")){
                int i=part(truck,name);
                if(i>=0 && !truck.partOpen(i)){
                    truck.setPartOpen(i,true);
                    extended|=1<<i;
                }
            }
        }
        void stow(){
            if(extended==0 || source.truck().isRemoved())return;
            for(int i=0;i<8;i++)if((extended&(1<<i))!=0)source.truck().setPartOpen(i,false);
        }
        int stage(){return target==null?1:pulling?3:2;}
        void pause(){pulling=false;pullingTicks=blocked=0;}
    }
    public static int stage(ServerPlayer p){Link l=links.get(p);return l==null?0:l.stage();}
    private static boolean reserved(PickupTruckEntity t){
        for(Link l:links.values())if(l.source.truck()==t||l.target!=null&&l.target.truck()==t)return true;
        return false;
    }
    private static void sync(ServerPlayer p,Link l,boolean drop){
        var a=l.source;var b=l.target;
        var m=new State(p.getId(),a.truck().getId(),b==null?0:b.truck().getId(),
            drop?0:l.stage(),b==null?0:b.forward(),b==null?0:b.up());
        if(!p.isRemoved()&&p.connection!=null)PacketDistributor.sendToPlayer(p,m);
        Vec3 o=a.truck().position();
        if(a.truck().level() instanceof ServerLevel level)
            PacketDistributor.sendToPlayersNear(level,p,o.x,o.y,o.z,84,m);
    }
    private static void notice(ServerPlayer p,String s){
        if(!p.isRemoved() && p.connection!=null)p.displayClientMessage(Component.literal(s),true);
    }
    private static void sound(Point a,SoundEvent sound,float pitch){
        Vec3 v=a.pos();
        a.truck().level().playSound(null,v.x,v.y,v.z,sound,SoundSource.BLOCKS,.58f,pitch);
    }
    private static boolean operator(ServerPlayer p){
        return !p.isRemoved()&&p.isAlive()&&!p.isSleeping()&&!p.isSpectator();
    }
    private static String check(ServerPlayer p,PickupTruckEntity e,boolean source){
        if(e.isRemoved()||e.level()!=p.level()||!e.isAlive())return "车辆已离开";
        var v=VetturaApi.vehicle(e).orElse(null);
        if(v==null||!v.valid()||source&&winch(v.model())==null)return "车辆不可用";
        if(v.locked())return "请先解锁两辆车";
        if(v.owner().isPresent()&&!p.isCreative()
            && !v.hasAccess(p.getUUID())&&!v.hasKey(p))return "需要车主授权或对应车钥匙";
        if(e.tipped()||v.wrecked())return "请先扶正或修复车辆";
        if(!source&&!e.getPassengers().isEmpty())return "请让被拖车辆的乘员先下车";
        if(source&&e.getControllingPassenger()!=null&&e.getControllingPassenger()!=p)
            return "请让救援车驾驶员先下车";
        if(e.devPhysics()==null)return "车辆正在加载";
        return null;
    }
    public static void press(ServerPlayer p){
        if(!operator(p)||p.isPassenger()||p.containerMenu!=p.inventoryMenu)return;
        long now=p.level().getGameTime();
        Long then=last.get(p);
        if(then!=null&&now>=then&&now-then<4)return;
        last.put(p,now);
        Link l=links.get(p);
        if(l!=null&&l.target!=null)return;
        Point hit=pick(p,l==null?null:l.source.truck());
        if(hit==null){notice(p,l==null?"瞄准前绞盘，或工程车尾部的救援钩":"对准另一辆车的前杠或后杠中央");return;}
        String issue=check(p,hit.truck(),l==null);
        if(issue!=null){notice(p,issue);return;}
        if(reserved(hit.truck())){notice(p,"这辆车已经接了绞盘");return;}
        if(speed(hit.truck())>.30){notice(p,"请先停稳车辆");return;}
        if(l==null){
            l=new Link(hit,now);links.put(p,l);l.deploy();
            sound(hit,SoundEvents.CHAIN_PLACE,1.17f);
            notice(p,hit.crane()?"支腿已展开，请对准受困车辆的前杠或后杠挂钩":"已取钩，走到待救车辆的前杠或后杠旁");
        }else{
            issue=check(p,l.source.truck(),true);
            if(issue!=null){release(p,issue);return;}
            if(speed(l.source.truck())>.3){notice(p,"请先停稳救援车");return;}
            Vec3 line=hit.pos().subtract(l.source.pos());
            if(line.length()>MAX){notice(p,"绳长上限 20 米，请靠近一点");return;}
            if(line.horizontalDistance()<stopHeightAdjusted(l.source.truck().vehicleType().id,line.y)+.28){notice(p,"两车太近，请留出牵引距离");return;}
            if(!aligned(l.source,hit,line)){notice(p,l.source.overhead()?"让工程车车尾对准待救车辆的前杠或后杠":"让救援车车头对着要挂钩的那一端");return;}
            if(!clear(p,l.source.pos(),hit.pos())){notice(p,"钢缆被挡住了，请清理两车之间的障碍");return;}
            l.target=hit;l.deadline=now+2400;
            sound(hit,SoundEvents.CHAIN_PLACE,.79f);
            notice(p,"已挂钩，站到车道旁，再按住绞盘键收绳");
        }
        sync(p,l,false);
    }
    public static void hold(ServerPlayer p,boolean on){
        Link l=links.get(p);
        if(l==null||l.target==null)return;
        if(!on){if(l.pulling){l.pause();sync(p,l,false);}return;}
        if(!operator(p)||p.containerMenu!=p.inventoryMenu)return;
        long now=p.level().getGameTime();
        l.signal=now+9;l.deadline=now+2400;
        if(!l.pulling){
            if(l.warning>now||l.lastStart==now)return;
            l.lastStart=now;
            l.pulling=true;l.best=l.source.pos().distanceTo(l.target.pos());
            sync(p,l,false);
        }
    }
    private static void release(ServerPlayer p,String reason){
        Link l=links.remove(p);
        if(l==null)return;
        l.stow();
        sync(p,l,true);
        if(!l.source.truck().isRemoved())sound(l.source,SoundEvents.CHAIN_FALL,.93f);
        if(reason!=null)notice(p,reason);
    }
    public static void detach(ServerPlayer p){release(p,"已收回绞盘钢缆");}
    private static double speed(PickupTruckEntity t){
        var q=t.devPhysics();
        if(q==null)return Double.POSITIVE_INFINITY;
        double v=q.v.length();
        return Double.isFinite(v)?v:Double.POSITIVE_INFINITY;
    }
    private static void pause(ServerPlayer p,Link l,String reason){
        l.pause();l.warning=p.level().getGameTime()+12;
        sync(p,l,false);notice(p,reason);
    }
    private static boolean pathOccupied(ServerPlayer operator,Link l,Vec3 a,Vec3 b){
        Vec3 unit=b.subtract(a).multiply(1,0,1).normalize();
        double gap=a.subtract(b).horizontalDistance();
        var target=l.target.truck();
        for(Player other:operator.level().players()){
            if(other.isSpectator()||!other.isAlive()||other.getVehicle()==l.source.truck())continue;
            Vec3 pos=other.position();
            if(Math.abs(pos.y-b.y)>3.7)continue;
            Vec3 db=pos.subtract(a).multiply(1,0,1);
            double offset=db.dot(unit);
            if(offset>-.30 && offset<gap+.36 && db.subtract(unit.scale(offset)).length()<target.layout().halfWidth+.32)
                return true;
            var inside=target.local(pos);
            for(var box:target.layout().body)
                if(inside[0]>box.f0()-.18 && inside[0]<box.f1()+.18 && inside[1]>box.r0()-.18 &&
                    inside[1]<box.r1()+.18 && inside[2]>box.y0()-.42 && inside[2]<box.y1()+.3)return true;
        }
        return false;
    }
    private static void tick(ServerPlayer p,Link l){
        long now=p.level().getGameTime();
        var truck=l.source.truck();
        if(!operator(p)||(p.isPassenger()&&p.getVehicle()!=truck)){release(p,null);return;}
        if(now>=l.deadline){release(p,"绞盘闲置，钢缆已收回");return;}
        String why=check(p,truck,true);
        if(why!=null){release(p,why);return;}
        Vec3 a=l.source.pos();
        if(p.position().distanceToSqr(a)>26*26){release(p,"距离太远，钢缆已收回");return;}
        if(l.target==null){
            if(p.isPassenger()||p.position().distanceToSqr(a)>22*22||speed(truck)>1.25){release(p,"钢缆已收回");return;}
        }else{
            var t=l.target.truck();
            why=check(p,t,false);
            if(why!=null){release(p,why);return;}
            Vec3 b=l.target.pos(),d=b.subtract(a);
            if(d.length()>MAX+.65||speed(truck)>2.4||speed(t)>4.25){release(p,"距离或车速超限，已自动脱钩");return;}
            double stop=stopHeightAdjusted(truck.vehicleType().id,d.y);
            if(d.horizontalDistance()<=stop){release(p,"牵引完成，已自动脱钩");return;}
            if(!aligned(l.source,l.target,d)){release(p,"牵引角度过大，已自动脱钩");return;}
            if(!clear(p,a,b)){release(p,"钢缆受阻，已自动脱钩");return;}
            if(l.pulling&&(now>=l.signal||p.containerMenu!=p.inventoryMenu)){l.pause();sync(p,l,false);}
            if(l.pulling){
                if(pathOccupied(p,l,a,b)){pause(p,l,"有人在牵引路径上或车内，请先让开");return;}
                if(speed(truck)>.55){pause(p,l,"请先停稳救援车");return;}
                if(l.source.overhead()){
                    // Take the slack out with the native equipment animation
                    // before hauling. This also works if the hook began raised.
                    int tool=part(truck,l.source.crane()?"hook":"grab");
                    if(tool<0){release(p,"工程车部件配置不匹配");return;}
                    if(truck.partOpen(tool)){
                        truck.setPartOpen(tool,false);
                        l.best=Double.POSITIVE_INFINITY;
                        l.blocked=0;
                        return;
                    }
                    if(l.source.crane())l.deploy();
                }
                if(l.best-d.length()>.15){l.best=d.length();l.blocked=0;}
                if(++l.blocked>65){release(p,"车辆受阻，请清理车轮前的障碍后再试");return;}
                pull(l,a,b,stop);
                if((l.pullingTicks++%9)==0)sound(l.source,SoundEvents.CHAIN_HIT,.74f);
            }
        }
        if(now%10==0)sync(p,l,false);
    }
    /** A stationary recovery winch: only the unoccupied target is moved by the
     * server. Leave integration, tyre friction, suspension and collisions to Vettura. */
    private static void pull(Link l,Vec3 a,Vec3 b,double stop){
        var truck=l.target.truck();
        var ph=truck.devPhysics();
        Vec3 line=a.subtract(b);
        double distance=line.horizontalDistance(),mass=truck.spec().mass;
        double goal=Math.min(rig(l.source.truck().vehicleType().id).speed(), .63+Math.max(0,distance-stop)*.82);
        double rise=l.source.overhead()?.52:.28;
        Vec3 dir=new Vec3(line.x,Math.clamp(line.y,-.12*distance,rise*distance),line.z).normalize();
        double closing=ph.v.x*dir.x+ph.v.y*dir.y+ph.v.z*dir.z;
        // 128 kN on road winches, 176 kN on engineering rigs, at 20 Hz.
        double dv=Math.clamp(goal-closing,0,Math.min(.68,(l.source.overhead()?8800.0:6400.0)/mass));
        // The boom steepens as the vehicle gets closer. Limit speed on
        // the ground independently of the vertical component of the line.
        if(l.source.overhead()){
            double along=(ph.v.x*line.x+ph.v.z*line.z)/distance;
            dv=Math.min(dv,(goal-along)/dir.horizontalDistance());
        }
        if(dv<=.0001)return;
        Vec3 impulse=dir.scale(dv*mass);
        ph.shove(b.x,b.y,b.z,impulse.x,impulse.y,impulse.z);
    }
    @SubscribeEvent public static void start(ServerTickEvent.Pre e){
        if(links.isEmpty())return;
        for(var p:List.copyOf(links.keySet())){
            Link l=links.get(p);
            if(l!=null && p.getServer()==e.getServer())tick(p,l);
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){
        if(e.getEntity() instanceof ServerPlayer p){release(p,null);last.remove(p);}
    }
    @SubscribeEvent public static void changeWorld(PlayerEvent.PlayerChangedDimensionEvent e){
        if(e.getEntity() instanceof ServerPlayer p){release(p,null);last.remove(p);}
    }
    @SubscribeEvent public static void shutdown(ServerStoppedEvent e){links.values().forEach(Link::stow);links.clear();last.clear();}
}
