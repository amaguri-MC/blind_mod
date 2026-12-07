package amaguri.trio.viewer.client.mixin;

import amaguri.trio.viewer.client.ViewerClient;
import amaguri.trio.viewer.client.ViewerInject;
import java.util.List;
import java.nio.file.Path;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 視点主のロック中は、GLFW から来た本物のマウス入力を止める（注入中フラグが立っているときは通す）。 */
@Mixin(MouseHandler.class)
public abstract class ViewerMouseHandlerMixin {
	@Inject(method = "onButton(JLnet/minecraft/client/input/MouseButtonInfo;I)V", at = @At("HEAD"), cancellable = true)
	private void trio$viewerBlockButton(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
		if (!ViewerInject.injecting && ViewerClient.lockedMouse()) ci.cancel();
	}

	@Inject(method = "onScroll(JDD)V", at = @At("HEAD"), cancellable = true)
	private void trio$viewerBlockScroll(long window, double xo, double yo, CallbackInfo ci) {
		if (!ViewerInject.injecting && ViewerClient.lockedMouse()) ci.cancel();
	}

	@Inject(method = "onMove(JDD)V", at = @At("HEAD"), cancellable = true)
	private void trio$viewerBlockMove(long window, double x, double y, CallbackInfo ci) {
		if (!ViewerInject.injecting && ViewerClient.lockedMouse()) ci.cancel();
	}

	@Inject(method = "onDrop(JLjava/util/List;I)V", at = @At("HEAD"), cancellable = true)
	private void trio$viewerBlockDrop(long window, List<Path> paths, int failed, CallbackInfo ci) {
		if (!ViewerInject.injecting && ViewerClient.lockedMouse()) ci.cancel();
	}
}
