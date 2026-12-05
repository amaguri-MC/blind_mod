package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import net.minecraft.client.renderer.WorldBorderRenderer;
import net.minecraft.client.renderer.state.level.WorldBorderRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 操作役のときはワールドボーダーを描かない。 */
@Mixin(WorldBorderRenderer.class)
public abstract class ViewWorldBorderMixin {
	@Inject(method = "render(Lnet/minecraft/client/renderer/state/level/WorldBorderRenderState;Lnet/minecraft/world/phys/Vec3;DD)V",
			at = @At("HEAD"), cancellable = true)
	private void trioView$noBorder(WorldBorderRenderState state, Vec3 pos, double a, double b, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}
}
