package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import amaguri.trio.operator.view.OperatorView;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 視点主の実体だけ光レベル最大（暗い場所でも身体がはっきり見える）。 */
@Mixin(EntityRenderer.class)
public abstract class ViewEntityRendererMixin {
	@Inject(method = "getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I", at = @At("HEAD"), cancellable = true)
	private void trioView$bright(Entity entity, float partial, CallbackInfoReturnable<Integer> cir) {
		if (OperatorState.active() && OperatorView.isViewer(entity)) cir.setReturnValue(OperatorView.FULL_BRIGHT);
	}
}
