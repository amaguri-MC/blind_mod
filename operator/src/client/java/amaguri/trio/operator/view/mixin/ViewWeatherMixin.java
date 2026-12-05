package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 操作役のときは雨・雪を描かない。 */
@Mixin(WeatherEffectRenderer.class)
public abstract class ViewWeatherMixin {
	@Inject(method = "render(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V",
			at = @At("HEAD"), cancellable = true)
	private void trioView$noWeather(Vec3 pos, WeatherRenderState state, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}
}
