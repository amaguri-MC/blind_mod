package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.view.OperatorView;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 操作役のときだけカメラを見下ろしに差し替え、detached 扱いにして視点主の身体を描かせる。 */
@Mixin(Camera.class)
public abstract class ViewCameraMixin {
	@Shadow private boolean detached;
	@Shadow protected abstract void setRotation(float yRot, float xRot);
	@Shadow protected abstract void setPosition(Vec3 pos);

	@Inject(method = "update(Lnet/minecraft/client/DeltaTracker;)V", at = @At("TAIL"))
	private void trioView$topDown(DeltaTracker dt, CallbackInfo ci) {
		Camera self = (Camera) (Object) this;
		float partial = dt.getGameTimeDeltaPartialTick(true);
		OperatorView.onCameraUpdate(self, partial, (pos, yaw, pitch) -> {
			this.setRotation(yaw, pitch);
			this.setPosition(pos);
			this.detached = true;
		});
	}
}
