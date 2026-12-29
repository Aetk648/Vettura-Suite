package galley;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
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
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

public final class Galley {
    public static final String ID="pinecamp_galley";
    record Input(boolean next) implements CustomPacketPayload{
        static final Type<Input> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(ID,"use"));
        static final StreamCodec<RegistryFriendlyByteBuf,Input> CODEC=StreamCodec.of(
          (b,m)->b.writeBoolean(m.next), b->new Input(b.readBoolean()));
        public Type<Input> type(){return TYPE;}
    }
    record Show(UUID id,String mode,CompoundTag data,Component hint) implements CustomPacketPayload {
        static final Type<Show> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(ID,"counter"));
        static final StreamCodec<RegistryFriendlyByteBuf,Show> CODEC=StreamCodec.of(
            (b,m)->{b.writeUUID(m.id);b.writeUtf(m.mode,32);b.writeNbt(m.data);
                ComponentSerialization.STREAM_CODEC.encode(b,m.hint);},
            b->new Show(b.readUUID(),b.readUtf(32),b.readNbt(),ComponentSerialization.STREAM_CODEC.decode(b)));
        public Type<Show> type(){return TYPE;}
    }
    static volatile Consumer<Show> receive=m->{};
    private static final WeakHashMap<ServerPlayer,Long> last=new WeakHashMap<>();
    private static final WeakHashMap<PickupTruckEntity,Show> sent=new WeakHashMap<>();
    public Galley(IEventBus bus){
        bus.addListener(Galley::register);
        NeoForge.EVENT_BUS.register(Galley.class);
    }
    private static void register(RegisterPayloadHandlersEvent e){
        var r=e.registrar("1").executesOn(HandlerThread.MAIN);
        r.playToServer(Input.TYPE,Input.CODEC,(msg,ctx)->{
            if(ctx.player() instanceof ServerPlayer p){
                long now=p.level().getGameTime();
                Long prev=last.get(p);
                if(prev!=null && now>=prev && now-prev<2)return;
                last.put(p,now);
                Kitchen.press(p,msg.next);
            }
        });
        r.playToClient(Show.TYPE,Show.CODEC,(msg,ctx)->receive.accept(msg));
    }
    private static Show view(PickupTruckEntity t){
        CompoundTag d=Kitchen.tag(t);
        String k=Kitchen.mode(t);
        CompoundTag active;
        if(k.equals("grill")){
            active=new CompoundTag();
            if(d.contains("food"))active.put("food",d.getCompound("food").copy());
            active.putBoolean("ready",Kitchen.done(d));
        }else active=d.getCompound(k).copy();
        return new Show(t.getUUID(),k,active,Kitchen.status(t,d));
    }
    static void sync(PickupTruckEntity t){
        var s=view(t);
        sent.put(t,s);
        PacketDistributor.sendToPlayersTrackingEntity(t,s);
    }
    static void syncChanged(PickupTruckEntity t){
        var s=view(t);
        if(!s.equals(sent.get(t))){
            sent.put(t,s);
            PacketDistributor.sendToPlayersTrackingEntity(t,s);
        }
    }
    @SubscribeEvent public static void startTracking(PlayerEvent.StartTracking event){
        if(event.getEntity() instanceof ServerPlayer p && event.getTarget() instanceof PickupTruckEntity t &&
           t.getPersistentData().contains(Kitchen.KEY,10) && outrider.Cabin.from(t)!=null)
            PacketDistributor.sendToPlayer(p,view(t));
    }
    @SubscribeEvent public static void tick(EntityTickEvent.Post event){
        if(event.getEntity() instanceof PickupTruckEntity t && !t.level().isClientSide)Kitchen.cook(t);
    }
    @SubscribeEvent public static void gone(EntityLeaveLevelEvent e){
        if(!e.getLevel().isClientSide && e.getEntity() instanceof PickupTruckEntity t){
            sent.remove(t);Kitchen.forget(t);
        }
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent e){last.clear();sent.clear();Kitchen.reset();}
}
