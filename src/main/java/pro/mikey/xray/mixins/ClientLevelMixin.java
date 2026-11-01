package pro.mikey.xray.mixins;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.mikey.xray.xray.Controller;

/**
 * Every block change the client applies (sent by the server, predicted locally, pistons, explosions...)
 * goes through here on its way to the vanilla renderer. Forge's block events only fire on the server, so
 * this is how the scanner learns which sections to look at again, in multiplayer too.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    @Inject(method = "sendBlockUpdated", at = @At("HEAD"))
    private void xray$onBlockUpdate(BlockPos pos, BlockState oldState, BlockState newState, int flags, CallbackInfo ci) {
        if (oldState != newState && Controller.isActive())
            Controller.getSectionCache().markBlockDirty(pos.getX(), pos.getY(), pos.getZ());
    }
}
