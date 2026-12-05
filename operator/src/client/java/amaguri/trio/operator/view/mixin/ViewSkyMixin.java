package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 操作役のときは空（空色・太陽・月・星・日の出・エンド空）を描かない。 */
@Mixin(SkyRenderer.class)
public abstract class ViewSkyMixin {
	@Inject(method = "renderSkyDisc(I)V", at = @At("HEAD"), cancellable = true)
	private void trioView$skyDisc(int color, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}

	@Inject(method = "renderDarkDisc()V", at = @At("HEAD"), cancellable = true)
	private void trioView$darkDisc(CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}

	@Inject(method = "renderSunMoonAndStars(Lcom/mojang/blaze3d/vertex/PoseStack;FFFLnet/minecraft/world/level/MoonPhase;FF)V",
			at = @At("HEAD"), cancellable = true)
	private void trioView$celestial(PoseStack pose, float a, float b, float c, MoonPhase phase, float d, float e,
			CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}

	@Inject(method = "renderSunriseAndSunset(Lcom/mojang/blaze3d/vertex/PoseStack;FI)V", at = @At("HEAD"), cancellable = true)
	private void trioView$sunrise(PoseStack pose, float a, int color, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}

	@Inject(method = "renderEndSky()V", at = @At("HEAD"), cancellable = true)
	private void trioView$endSky(CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}

	@Inject(method = "renderEndFlash(Lcom/mojang/blaze3d/vertex/PoseStack;FFF)V", at = @At("HEAD"), cancellable = true)
	private void trioView$endFlash(PoseStack pose, float a, float b, float c, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}
}
