package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 操作役のときはブロック実体・ひび割れ・ブロックの枠線を描画状態に入れない。 */
@Mixin(LevelExtractor.class)
public abstract class ViewLevelExtractorMixin {
	@Inject(method = "extractVisibleBlockEntities(Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/state/level/LevelRenderState;)V",
			at = @At("HEAD"), cancellable = true)
	private void trioView$noBlockEntities(Camera cam, float partial, LevelRenderState state, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}

	@Inject(method = "extractBlockDestroyAnimation(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/state/level/LevelRenderState;)V",
			at = @At("HEAD"), cancellable = true)
	private void trioView$noDestroy(Camera cam, LevelRenderState state, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}

	@Inject(method = "extractBlockOutline(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/state/level/LevelRenderState;)V",
			at = @At("HEAD"), cancellable = true)
	private void trioView$noOutline(Camera cam, LevelRenderState state, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}
}
