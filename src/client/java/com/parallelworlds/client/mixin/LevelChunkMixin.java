package com.parallelworlds.client.mixin;

import com.parallelworlds.client.ConnectionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void captureChangedBlock(BlockPos pos, BlockState state, int flags,
                                     CallbackInfoReturnable<BlockState> result) {
        var previous = result.getReturnValue();
        if (previous == null) return;
        LevelChunk chunk = (LevelChunk) (Object) this;
        ConnectionManager.captureBlockEdit(chunk.getLevel(), pos, previous, chunk.getBlockState(pos));
    }
}
