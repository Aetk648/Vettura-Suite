package galley;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/** A short-lived view for exactly one utensil, on exactly the cooking thread.
 * Do not install block entities into a world chunk occupied by a vehicle. */
public final class Scope {
    private record View(Thread owner, BlockEntity tool) {}
    private static volatile View current;
    private Scope() {}
    public static <T> T run(BlockEntity be, Supplier<T> task) {
        Level level=be.getLevel();
        if(level==null || level.isClientSide) return task.get();
        if(!level.getServer().isSameThread()) throw new IllegalStateException("Cooking outside server thread");
        View previous=current;
        current=new View(Thread.currentThread(),be);
        try { return task.get(); }
        finally { current=previous; }
    }
    public static BlockEntity at(Object level, BlockPos at) {
        View v=current;
        if(v==null || v.owner()!=Thread.currentThread())return null;
        BlockEntity tool=v.tool();
        return level==tool.getLevel() && tool.getBlockPos().equals(at) ? tool : null;
    }
}
