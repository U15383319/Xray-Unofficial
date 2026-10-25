package pro.mikey.xray.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.mikey.xray.xray.Controller;

/**
 * Every block change the client applies (sent by the server, predicted locally, pistons, explosions...)
 * goes through here on its way to the vanilla renderer. 1.16 has no listener or Forge event for this on
 * the client, so this is how the scanner learns which sections to look at again.
 */
@Mixin(ClientWorld.class)
public abstract class ClientWorldMixin
{
    @Inject(method = "notifyBlockUpdate", at = @At("HEAD"))
    private void xray$onBlockUpdate( BlockPos pos, BlockState oldState, BlockState newState, int flags, CallbackInfo ci )
    {
        if( oldState != newState && Controller.isActive() )
            Controller.getSectionCache().markBlockDirty( pos.getX(), pos.getY(), pos.getZ() );
    }
}
