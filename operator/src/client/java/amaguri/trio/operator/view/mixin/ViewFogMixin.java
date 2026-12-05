package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 操作役のときは霧を黒にし、視点主の身体が霧（盲目など）で消えないよう遠くへ押しやる。 */
@Mixin(FogRenderer.class)
public abstract class ViewFogMixin {
	@Inject(method = "setupFog(Lnet/minecraft/client/Camera;ILnet/minecraft/client/DeltaTracker;FLnet/minecraft/client/multiplayer/ClientLevel;)Lnet/minecraft/client/renderer/fog/FogData;",
			at = @At("RETURN"))
	private void trioView$blackFog(Camera cam, int a, DeltaTracker dt, float b, ClientLevel level,
			CallbackInfoReturnable<FogData> cir) {
		if (OperatorState.active()) blackout(cir.getReturnValue());
	}

	@Inject(method = "updateBuffer(Lnet/minecraft/client/renderer/fog/FogData;)V", at = @At("HEAD"))
	private void trioView$blackBuffer(FogData data, CallbackInfo ci) {
		if (OperatorState.active()) blackout(data);
	}

	private static void blackout(FogData d) {
		if (d == null) return;
		if (d.color != null) d.color.set(0f, 0f, 0f, 1f);
		d.environmentalStart = 4096f;
		d.environmentalEnd = 8192f;
		d.renderDistanceStart = 4096f;
		d.renderDistanceEnd = 8192f;
	}
}
