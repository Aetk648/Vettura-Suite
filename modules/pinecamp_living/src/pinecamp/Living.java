package pinecamp;

import com.antaurora.vettura.api.VetturaVehicle;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.HandlerThread;

public final class Living {
    public static final String ID="pinecamp_living";
    private static final Map<Entity,Slide> MANUAL=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> LAST=new WeakHashMap<>();
    static volatile BiConsumer<UUID,Integer> receive=(id,bits)->{};
    record Use(UUID id,int target,boolean preview) implements CustomPacketPayload {
        static final Type<Use> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ID,"use"));
        static final StreamCodec<RegistryFriendlyByteBuf,Use> CODEC = StreamCodec.of(
            (b,v)->{b.writeUUID(v.id);b.writeByte(v.target);b.writeBoolean(v.preview);},
            b->new Use(b.readUUID(),b.readUnsignedByte(),b.readBoolean()));
        @Override public Type<Use> type(){return TYPE;}
    }
    record State(UUID id,int mask) implements CustomPacketPayload {
        static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ID,"state"));
        static final StreamCodec<RegistryFriendlyByteBuf,State> CODEC = StreamCodec.of(
            (b,v)->{b.writeUUID(v.id);b.writeShort(v.mask);},
            b->new State(b.readUUID(),b.readUnsignedShort()&Furniture.ALL));
        @Override public Type<State> type(){return TYPE;}
    }
    private static final class Slide {
        int bits;
        long deadline;
    }
    public Living(IEventBus modBus) {
        modBus.addListener(Living::registerNetwork);
        NeoForge.EVENT_BUS.register(Living.class);
        NeoForge.EVENT_BUS.register(Bunks.class);
    }
    private static void registerNetwork(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("8").executesOn(HandlerThread.MAIN);
        registrar.playToServer(Use.TYPE, Use.CODEC, (msg,ctx)->{
            if(ctx.player() instanceof ServerPlayer player && msg.target>=0 && msg.target<=Furniture.RIGHT_BED)
                use(player,msg);
        });
        registrar.playToClient(State.TYPE, State.CODEC, (msg,ctx)-> receive.accept(msg.id,msg.mask&Furniture.ALL));
    }
    static void request(UUID id,int index,boolean preview) {
        PacketDistributor.sendToServer(new Use(id,index,preview));
    }
    private static int manual(Entity e) {
        Slide s=MANUAL.get(e);
        return s==null?0:s.bits;
    }
    static void sync(Entity e,int inventory) {
        if(!e.isRemoved()) PacketDistributor.sendToPlayersTrackingEntity(e,
            new State(e.getUUID(),inventory|manual(e)));
    }
    @SubscribeEvent public static void onTrack(PlayerEvent.StartTracking event) {
        if(!(event.getEntity() instanceof ServerPlayer p))return;
        Entity e=event.getTarget();
        if(!(e instanceof com.antaurora.vettura.vehicle.PickupTruckEntity) || Cabin.from(e)==null)return;
        int bits=Drawers.mask(e)|manual(e);
        PacketDistributor.sendToPlayer(p,new State(e.getUUID(),bits));
    }
    private static void use(ServerPlayer p, Use request) {
        if(p.isRemoved() || p.isSleeping() || p.isPassenger() || !p.isAlive() || p.containerMenu!=p.inventoryMenu)return;
        long t=p.level().getGameTime();
        Long prev=LAST.get(p);
        if(prev!=null && t>=prev && t-prev<4)return;
        LAST.put(p,t);
        VetturaVehicle rv=Cabin.find(p,request.id);
        if(rv==null || !Cabin.inside(p,rv))return;
        if(!Cabin.allowed(p,rv)){notice(p,"房车已上锁");return;}
        if(!Cabin.parked(rv)){notice(p,"请先停稳房车");return;}
        Entity e=rv.entity();
        int index=Furniture.pick(p,rv,Drawers.mask(e)|manual(e));
        // Never trust the requested index alone. A stale aim may occur while turning.
        if(index<0 || index!=request.target){notice(p,"请对准床沿或把手，再试一次");return;}
        if(index>=Furniture.DRAWERS){
            if(MANUAL.remove(e)!=null)sync(e,Drawers.mask(e));
            // Slot 1 may be a loft, Roadcrew window berth or Frostline left single.
            Bunks.start(p,e,PolarCabin.id(rv)>=0 ? index-Furniture.REAR : index>=Furniture.LEFT_BED ? 1+index-Furniture.LEFT_BED : index-Furniture.REAR);
        } else if(request.preview) {
            Slide s=MANUAL.computeIfAbsent(e,k->new Slide());
            s.deadline=t+400;
            s.bits^=1<<index;
            if(s.bits==0)MANUAL.remove(e);
            sync(e,Drawers.mask(e));
        } else {
            Slide s=MANUAL.get(e);
            if(s!=null){
                s.bits&=~(1<<index);
                if(s.bits==0)MANUAL.remove(e);
            }
            Drawers.open(p,e,index);
            sync(e,Drawers.mask(e));
        }
    }
    static void notice(ServerPlayer p,String s) {p.displayClientMessage(Component.literal(s),true);}
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if(MANUAL.isEmpty())return;
        var it=MANUAL.entrySet().iterator();
        while(it.hasNext()){
            var en=it.next();Entity e=en.getKey();
            if(e==null || e.isRemoved()){it.remove();continue;}
            if(e.level().getGameTime()>=en.getValue().deadline || !Cabin.parked(Cabin.from(e))){
                it.remove();
                sync(e,Drawers.mask(e));
            }
        }
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event){MANUAL.clear();LAST.clear();}
}
