package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 操作役のときは視錐台による間引きを止める（カメラを後ろ上空へ動かしても元の向きで間引かれるため）。 */
@Mixin(Frustum.class)
public abstract class ViewFrustumMixin {
	@Inject(method = "isVisible(Lnet/minecraft/world/phys/AABB;)Z", at = @At("HEAD"), cancellable = true)
	private void trioView$allVisible(AABB box, CallbackInfoReturnable<Boolean> cir) {
		if (OperatorState.active()) cir.setReturnValue(true);
	}

	@Inject(method = "cubeInFrustum(Lnet/minecraft/world/level/levelgen/structure/BoundingBox;)I", at = @At("HEAD"), cancellable = true)
	private void trioView$allInside(BoundingBox box, CallbackInfoReturnable<Integer> cir) {
		if (OperatorState.active()) cir.setReturnValue(org.joml.FrustumIntersection.INSIDE);
	}

	@Inject(method = "pointInFrustum(DDD)Z", at = @At("HEAD"), cancellable = true)
	private void trioView$pointVisible(double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
		if (OperatorState.active()) cir.setReturnValue(true);
	}
}
