package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 操作役のときは雲を描かない。 */
@Mixin(CloudRenderer.class)
public abstract class ViewCloudMixin {
	@Inject(method = "render(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V",
			at = @At("HEAD"), cancellable = true)
	private void trioView$noClouds(int a, CloudStatus status, float b, int c, Vec3 pos, long d, float e, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}
}
