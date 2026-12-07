package amaguri.trio.viewer.client.mixin;

import amaguri.trio.viewer.client.ViewerClient;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** GLFW に直接聞く「キーが押されているか」を、注入したキーの状態で答える（ロック中は本物のキーは押されていないことにする）。 */
@Mixin(InputConstants.class)
public abstract class ViewerModifierMixin {
	@Inject(method = "isKeyDown(Lcom/mojang/blaze3d/platform/Window;I)Z", at = @At("RETURN"), cancellable = true)
	private static void trio$viewerIsKeyDown(Window window, int key, CallbackInfoReturnable<Boolean> cir) {
		if (!ViewerClient.viewerActive()) return;
		boolean r = cir.getReturnValueZ();
		if (ViewerClient.lockedKeyboard()) r = false;
		if (ViewerClient.isInjectedKeyHeld(key)) r = true;
		if (r != cir.getReturnValueZ()) cir.setReturnValue(r);
	}
}
