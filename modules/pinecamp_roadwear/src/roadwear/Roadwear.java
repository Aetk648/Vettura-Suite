package roadwear;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vettura.vehicle.VehicleDamage;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.HandlerThread;

public final class Roadwear {
    public static final String ID="pinecamp_roadwear";
    public static final String TAG=ID+":finish";
    public static final String WEATHER=ID+":weather";
    private static final String MATE="sandline:mate", TRACKED_MATE="icefield:mate";
    private static final int STEP=5;
    private static final VehicleDamage.Zone[] ZONES=VehicleDamage.Zone.values();
    private static final Map<Entity,Journal> JOURNALS=new WeakHashMap<>();
    public static volatile Consumer<Snapshot> receive=s->{};

    public Roadwear(IEventBus bus) {
        bus.addListener(Roadwear::register);
        NeoForge.EVENT_BUS.register(Roadwear.class);
        NeoForge.EVENT_BUS.register(Rinse.class);
    }

    /** Bounded, one-way snapshots with zero-suppressed environmental channels. The client never reports distance or health. */
    public record Snapshot(int entity, UUID id, boolean initial, int[] values, int spray) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(ID,"finish"));
        static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((b,s)->{
            b.writeVarInt(s.entity); b.writeUUID(s.id); b.writeBoolean(s.initial);
            for(int i=0;i<Weathering.MUD;i++) b.writeShort(s.values[i]);
            long mask=0;
            for(int i=Weathering.MUD;i<Weathering.SIZE;i++)if(s.values[i]!=0)mask|=1L<<(i-Weathering.MUD);
            b.writeVarLong(mask);b.writeVarInt(s.spray);
            for(int i=Weathering.MUD;i<Weathering.SIZE;i++)if(s.values[i]!=0)b.writeShort(s.values[i]);
        },b->{
            int n=b.readVarInt(); UUID id=b.readUUID(); boolean first=b.readBoolean();
            int[] v=new int[Weathering.SIZE];
            for(int i=0;i<Weathering.MUD;i++) v[i]=b.readUnsignedShort();
            long mask=b.readVarLong();int spray=b.readVarInt();
            for(int i=Weathering.MUD;i<Weathering.SIZE;i++,mask>>>=1)if((mask&1)!=0)v[i]=b.readUnsignedShort();
            return new Snapshot(n,id,first,v,spray);
        });
        @Override public Type<Snapshot> type(){return TYPE;}
    }
    private static void register(RegisterPayloadHandlersEvent e) {
        e.registrar("2").executesOn(HandlerThread.MAIN).playToClient(Snapshot.TYPE,Snapshot.CODEC,
            (data,ctx)->receive.accept(data));
    }
    public static boolean debris(PickupTruckEntity t) {
        return t.vehicleType()!=null && t.vehicleType().id.getNamespace().equals("riverwreck");
    }
    private static boolean enabled(Entity e) {
        return e instanceof PickupTruckEntity t && t.vehicleType()!=null && !debris(t);
    }
    private static boolean controlled(Entity e) {
        if (!(e instanceof PickupTruckEntity t)) return false;
        if (t.getControllingPassenger()!=null) return true;
        // Empty coupled trailers inherit command only from their actual, reciprocal tractor.
        var data=t.getPersistentData();
        // Icefield keeps the tracked Panther's drawbar separate from Sandline.
        String key=data.hasUUID(TRACKED_MATE)?TRACKED_MATE:MATE;
        if(!data.hasUUID(key) || !(e.level() instanceof ServerLevel world)) return false;
        if(!(world.getEntity(data.getUUID(key)) instanceof PickupTruckEntity tractor)
                || tractor.isRemoved() || tractor.getControllingPassenger()==null) return false;
        var other=tractor.getPersistentData();
        return other.hasUUID(key) && other.getUUID(key).equals(e.getUUID());
    }
    private static final class Journal {
        final Finish finish;
        final Weathering weather;
        final Exposure exposure=new Exposure();
        final int[] losses=new int[Finish.CHANNELS];
        double x,y,z;
        int stamp, next;
        boolean dirty,active,wasRolling;
        Journal(Entity e) {
            finish=Finish.restore(e.getPersistentData().getIntArray(TAG));
            weather=Weathering.restore(e.getPersistentData().getIntArray(WEATHER));
            sample(e);
            active=finish.changing();
        }
        void sample(Entity e) {
            x=e.getX(); y=e.getY(); z=e.getZ(); stamp=e.tickCount;
        }
        Snapshot packet(Entity e,boolean initial) {
            return new Snapshot(e.getId(),e.getUUID(),initial,weather.view(finish),weather.spray());
        }
        void storeWeather(Entity e){
            if(weather.clear())e.getPersistentData().remove(WEATHER);
            else e.getPersistentData().putIntArray(WEATHER,weather.save());
        }
        void store(Entity e) {
            if(finish.clear()) e.getPersistentData().remove(TAG);
            else e.getPersistentData().putIntArray(TAG,finish.save());
        }
        void update(Entity e) {
            int dt=e.tickCount-stamp;
            if(dt<0 || dt>STEP*2){sample(e);return;}
            if(dt<STEP)return;
            double dx=e.getX()-x, dz=e.getZ()-z;
            double rise=e.getY()-y;
            double dy=e instanceof PickupTruckEntity?0:rise;
            double d2=dx*dx+dy*dy+dz*dz;
            // Ignore idling suspension noise, teleports, dragging an empty car and unloaded time.
            boolean rolling=d2>dt*dt*.000016 && d2<dt*dt*36.0 && controlled(e);
            sample(e);
            if(e instanceof PickupTruckEntity t){
                var damage=t.damage();
                losses[0]=Finish.deficit(damage.body());
                for(int i=0;i<ZONES.length;i++) losses[i+1]=Finish.deficit(damage.zone(ZONES[i]));
            }
            float repair=finish.repairFraction(losses);
            if(repair>0)weather.service(repair);
            if(finish.step(dt,rolling,losses)){
                store(e);
                dirty=true;
            }
            int splash=weather.spray();
            boolean change=exposure.tick(e,weather,dt,rolling,dx,rise,dz,!finish.clear());
            if(change){storeWeather(e);dirty=true;}
            boolean ramp=finish.changing() || weather.washing();
            if(change || ramp) next=Math.min(next,e.tickCount+(ramp?0:STEP));
            if(dirty && (active!=ramp || e.tickCount>=next || splash!=weather.spray()
                    || wasRolling!=rolling || (!ramp && !rolling))) {
                PacketDistributor.sendToPlayersTrackingEntity(e,packet(e,false));
                next=e.tickCount+(ramp?STEP:change?10:80);
                dirty=false;
            }
            wasRolling=rolling;active=ramp;
        }
    }
    @SubscribeEvent public static void tick(EntityTickEvent.Post event) {
        Entity e=event.getEntity();
        if(e.level().isClientSide || e.isRemoved() || !enabled(e))return;
        JOURNALS.computeIfAbsent(e,Journal::new).update(e);
    }
    @SubscribeEvent public static void track(PlayerEvent.StartTracking event) {
        var e=event.getTarget();
        if(event.getEntity() instanceof ServerPlayer p && enabled(e)){
            var j=JOURNALS.computeIfAbsent(e,Journal::new);
            if(!j.finish.clear() || !j.weather.clear())PacketDistributor.sendToPlayer(p,j.packet(e,true));
        }
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event){
        if(!event.getLevel().isClientSide())JOURNALS.remove(event.getEntity());
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event){JOURNALS.clear();}
    static void wash(Entity e) {
        var j=JOURNALS.computeIfAbsent(e,Journal::new);
        j.finish.service();
        j.weather.service(1);
        j.storeWeather(e);
        j.store(e);
    }
    static Weathering weather(Entity e){return JOURNALS.computeIfAbsent(e,Journal::new).weather;}
    static Finish finish(Entity e) {return JOURNALS.computeIfAbsent(e,Journal::new).finish;}
    public static void serviced(PickupTruckEntity e) {
        if(e==null || !(e.level() instanceof ServerLevel) || !e.isAddedToLevel() || !enabled(e))return;
        wash(e);
    }
}
