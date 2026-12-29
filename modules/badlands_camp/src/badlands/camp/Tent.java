package badlands.camp;

import com.mojang.serialization.Codec;
import java.util.function.Supplier;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Lives on the truck, on both logical sides. Only the two switches belong in a save. */
record Tent(int flags, int moving, long start) {
    static final int FRAME = 1, CURTAIN = 2;
    private static final Tent DEFAULT = still(0);
    static final DeferredRegister<AttachmentType<?>> TYPES =
        DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Camp.ID);
    private static final Supplier<AttachmentType<Tent>> TYPE = TYPES.register("tent", () ->
        AttachmentType.builder(() -> DEFAULT)
            .serialize(Codec.intRange(0,3).xmap(Tent::still, Tent::flags))
            .sync(new AttachmentSyncHandler<Tent>() {
                // NeoForge includes the settled state with the entity spawn for late joiners.
                // Only live changes start a new animation, measured on the receiving side.
                @Override public void write(RegistryFriendlyByteBuf b, Tent t, boolean initial) {
                    b.writeByte(t.flags | (initial ? 0 : t.moving << 2));
                }
                @Override public Tent read(IAttachmentHolder holder, RegistryFriendlyByteBuf b, Tent old) {
                    int value = b.readUnsignedByte();
                    return new Tent(value & 3, value >> 2, ((Entity)holder).level().getGameTime());
                }
            }).build());

    private static Tent still(int flags) {return new Tent(flags, 0, 0);}
    static Tent of(Entity e) {
        Tent t=e.getExistingDataOrNull(TYPE);
        return t==null ? DEFAULT : t;
    }
    boolean folded() {return (flags & FRAME)!=0;}
    boolean closed() {return (flags & CURTAIN)!=0;}
    private int duration() {return moving==FRAME ? 18 : 9;}
    boolean busy(Entity e) {return moving!=0 && e.level().getGameTime()-start < duration();}
    boolean ready(Entity e) {return !folded() && (moving!=FRAME || !busy(e));}

    float pose(Entity e, int part, float partialTick) {
        float t=1;
        if(moving==part){
            t=Math.clamp((e.level().getGameTime()-start+partialTick)/duration(), 0f, 1f);
            t=t*t*(3-2*t);
        }
        return (flags & part)!=0 ? t : 1-t;
    }

    void toggle(Entity e, int part) {
        e.setData(TYPE, new Tent(flags ^ part, part, e.level().getGameTime()));
    }
}
