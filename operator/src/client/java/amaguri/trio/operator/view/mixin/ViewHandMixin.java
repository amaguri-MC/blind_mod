package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 操作役のときは一人称の手を描かない。 */
@Mixin(GameRenderer.class)
public abstract class ViewHandMixin {
	@Inject(method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;FLorg/joml/Matrix4fc;)V",
			at = @At("HEAD"), cancellable = true)
	private void trioView$hideHand(CameraRenderState cam, float partial, org.joml.Matrix4fc proj, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}
}
