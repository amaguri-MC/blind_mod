package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 操作役のときはパーティクルを描かない。 */
@Mixin(ParticlesRenderState.class)
public abstract class ViewParticlesMixin {
	@Inject(method = "submit(Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At("HEAD"), cancellable = true)
	private void trioView$noParticles(SubmitNodeCollector collector, CameraRenderState cam, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}
}
