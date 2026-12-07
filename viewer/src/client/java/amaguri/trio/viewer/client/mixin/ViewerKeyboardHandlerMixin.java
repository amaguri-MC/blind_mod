package amaguri.trio.viewer.client.mixin;

import amaguri.trio.viewer.client.ViewerClient;
import amaguri.trio.viewer.client.ViewerInject;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.PreeditEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 視点主のロック中は、GLFW から来た本物のキー・文字入力を止める。ESC の押下・解放だけは非常口のために検出する。 */
@Mixin(KeyboardHandler.class)
public abstract class ViewerKeyboardHandlerMixin {
	@Inject(method = "keyPress(JILnet/minecraft/client/input/KeyEvent;)V", at = @At("HEAD"), cancellable = true)
	private void trio$viewerBlockKey(long window, int action, KeyEvent event, CallbackInfo ci) {
		if (ViewerInject.injecting) return;
		if (event.key() == 256) {
			ViewerClient.onRealEscape(action); // 検出だけ。ESC は常にバニラへ通す
			return;
		}
		if (ViewerClient.tryChatKey(event, action) || ViewerClient.lockedKeyboard()) ci.cancel();
	}

	@Inject(method = "charTyped(JLnet/minecraft/client/input/CharacterEvent;)V", at = @At("HEAD"), cancellable = true)
	private void trio$viewerBlockChar(long window, CharacterEvent event, CallbackInfo ci) {
		if (!ViewerInject.injecting && ViewerClient.lockedKeyboard()) ci.cancel();
	}

	@Inject(method = "preeditCallback(JLnet/minecraft/client/input/PreeditEvent;)V", at = @At("HEAD"), cancellable = true)
	private void trio$viewerBlockPreedit(long window, PreeditEvent event, CallbackInfo ci) {
		if (!ViewerInject.injecting && ViewerClient.lockedKeyboard()) ci.cancel();
	}
}
