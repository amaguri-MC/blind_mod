package amaguri.trio.operator.input.mixin;

import amaguri.trio.operator.input.InputCapture;
import amaguri.trio.operator.input.LocalBlock;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** capturing() 中は視点回転・ボタン・ホイールをローカルで処理しない。マウス係は取り込んで送る。 */
@Mixin(value = MouseHandler.class, priority = 100)
public abstract class InputMouseHandlerMixin {
	@Shadow private double accumulatedDX;
	@Shadow private double accumulatedDY;

	@Inject(method = "turnPlayer(D)V", at = @At("HEAD"), cancellable = true)
	private void trio$captureTurn(double d, CallbackInfo ci) {
		if (amaguri.trio.viewer.client.ViewerInject.injecting || !LocalBlock.blocking()) return;
		if (LocalBlock.isMouse()) InputCapture.addMouseMove(this.accumulatedDX, this.accumulatedDY);
		amaguri.trio.operator.view.OperatorView.addOrbit(this.accumulatedDX, this.accumulatedDY); // 観察者のリプレイ中だけ効く
		this.accumulatedDX = 0.0;
		this.accumulatedDY = 0.0;
		ci.cancel();
	}

	@Inject(method = "onButton(JLnet/minecraft/client/input/MouseButtonInfo;I)V", at = @At("HEAD"), cancellable = true)
	private void trio$captureButton(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
		if (amaguri.trio.viewer.client.ViewerInject.injecting || !LocalBlock.blocking()) return;
		if (LocalBlock.isMouse()) InputCapture.addMouseButton(info.button(), action, info.modifiers());
		ci.cancel();
	}

	@Inject(method = "onScroll(JDD)V", at = @At("HEAD"), cancellable = true)
	private void trio$captureScroll(long window, double xo, double yo, CallbackInfo ci) {
		if (amaguri.trio.viewer.client.ViewerInject.injecting || !LocalBlock.blocking()) return;
		if (LocalBlock.isMouse()) InputCapture.addScroll(xo, yo);
		amaguri.trio.operator.view.OperatorView.addZoom(yo); // 観察者のリプレイ中だけ効く
		ci.cancel();
	}
}
