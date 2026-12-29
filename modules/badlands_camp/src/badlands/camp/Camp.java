package badlands.camp;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.HandlerThread;

public final class Camp {
    public static final String ID="badlands_camp";
    private static final Map<ServerPlayer,Long> LAST=new WeakHashMap<>();
    record Use(UUID id, Cabin.Action action) implements CustomPacketPayload {
        static final Type<Use> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(ID,"use"));
        static final StreamCodec<RegistryFriendlyByteBuf,Use> CODEC=StreamCodec.of(
                (b,v)->{b.writeUUID(v.id);b.writeEnum(v.action);}, b->new Use(b.readUUID(),b.readEnum(Cabin.Action.class)));
        @Override public Type<Use> type(){return TYPE;}
    }
    public Camp(IEventBus modBus) {
        Tent.TYPES.register(modBus);
        modBus.addListener(Camp::network);
        NeoForge.EVENT_BUS.register(Bunks.class);
    }
    private static void network(RegisterPayloadHandlersEvent event) {
        event.registrar("2").executesOn(HandlerThread.MAIN).playToServer(Use.TYPE,Use.CODEC,
            (msg,ctx)->{ if(ctx.player() instanceof ServerPlayer player)use(player,msg.id,msg.action); });
    }
    static void request(Cabin.Pick pick){PacketDistributor.sendToServer(new Use(pick.vehicle().id(),pick.action()));}
    private static void say(ServerPlayer p,String text){p.displayClientMessage(Component.literal(text),true);}
    public static void use(ServerPlayer p,UUID id,Cabin.Action requested){
        if(p.isRemoved() || p.isSleeping() || p.containerMenu!=p.inventoryMenu)return;
        long t=p.level().getGameTime();
        Long last=LAST.get(p);
        if(last!=null && t>=last && t-last<5)return;
        LAST.put(p,t);
        var pick=Cabin.pick(p);
        // Explicit destinations reject stale requests (two players clicking the same latch).
        if(pick==null || !id.equals(pick.vehicle().id()) || requested!=pick.action())return;
        var v=pick.vehicle();
        if(!Cabin.allowed(p,v)){say(p,"车门已锁");return;}
        if(!Cabin.parked(v)){say(p,"请先停稳车辆");return;}
        var e=v.entity();
        var tent=Tent.of(e);
        if(tent.busy(e)){say(p,"请等帐篷调整完毕");return;}
        if(requested==Cabin.Action.SLEEP){Bunks.start(p,v);return;}
        boolean frame=requested==Cabin.Action.FOLD || requested==Cabin.Action.DEPLOY;
        var level=p.serverLevel();
        if(frame){
            var box=Cabin.sweep(v);
            if(Bunks.occupied(v) || !level.getEntitiesOfClass(LivingEntity.class,box,
                who->who.isAlive() && !who.isSpectator() && !who.isPassenger()).isEmpty()){
                say(p,"车顶有人或动物，请先离开帐篷");return;
            }
            if(tent.folded() && (box.maxY>level.getMaxBuildHeight()
                    || level.getBlockCollisions(p,box).iterator().hasNext())){
                say(p,"车顶空间不足，无法展开帐篷");return;
            }
        }
        tent.toggle(e,frame?Tent.FRAME:Tent.CURTAIN);
        var sound=switch(requested){
            case FOLD -> SoundEvents.BAMBOO_WOOD_TRAPDOOR_CLOSE;
            case DEPLOY -> SoundEvents.BAMBOO_WOOD_TRAPDOOR_OPEN;
            case CLOSE -> SoundEvents.WOOL_PLACE;
            default -> SoundEvents.WOOL_BREAK;
        };
        var at=Cabin.world(v,Cabin.aim(v));
        level.playSound(null,at.x,at.y,at.z,sound,SoundSource.BLOCKS,.65f,1.1f);
    }
}
