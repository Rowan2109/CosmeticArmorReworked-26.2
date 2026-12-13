package lain.mods.cos.init.neoforge.mixins;

import lain.mods.cos.impl.client.PlayerRenderHandler;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// The whole render state of a player is built in createRenderState: the renderer's extractRenderState first, then the
// render state modifiers other mods register. Both see the cosmetic armor.
@Mixin(EntityRenderer.class)
public abstract class MixinEntityRenderer {

    @Inject(method = "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("HEAD"))
    private void CosArmor_onCreateRenderState(Entity entity, float partialTicks, CallbackInfoReturnable<EntityRenderState> info) {
        if (entity instanceof AbstractClientPlayer player)
            PlayerRenderHandler.INSTANCE.onExtractPlayerRenderState(player, partialTicks);
    }

    @Inject(method = "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("RETURN"))
    private void CosArmor_onFinishRenderState(Entity entity, float partialTicks, CallbackInfoReturnable<EntityRenderState> info) {
        if (entity instanceof AbstractClientPlayer player)
            PlayerRenderHandler.INSTANCE.onFinishPlayerRenderState(player, partialTicks);
    }

}
