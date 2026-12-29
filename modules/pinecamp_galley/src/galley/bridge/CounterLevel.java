package galley.bridge;

import galley.Scope;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cookery reads each pot by its block position, and updates oil and lid block properties.
 * An unscoped access, another coordinate, dimension or thread always uses the real level. */
@Mixin(value=Level.class, remap=false)
abstract class CounterLevel {
    @Inject(method="getBlockState",at=@At("HEAD"),cancellable=true)
    private void galley$read(BlockPos pos,CallbackInfoReturnable<BlockState> result){
        BlockEntity be=Scope.at(this,pos);
        if(be!=null)result.setReturnValue(be.getBlockState());
    }
    @Inject(method="getBlockEntity",at=@At("HEAD"),cancellable=true)
    private void galley$find(BlockPos pos,CallbackInfoReturnable<BlockEntity> result){
        BlockEntity be=Scope.at(this,pos);
        if(be!=null)result.setReturnValue(be);
    }
    @Inject(method="setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",at=@At("HEAD"),cancellable=true)
    private void galley$write(BlockPos pos,BlockState state,int flags,int depth,CallbackInfoReturnable<Boolean> result){
        BlockEntity be=Scope.at(this,pos);
        if(be==null)return;
        // Never let a mobile tool replace terrain or place anything in the aisle.
        boolean same=state.is(be.getBlockState().getBlock());
        if(same)be.setBlockState(state);
        result.setReturnValue(same);
    }
}
