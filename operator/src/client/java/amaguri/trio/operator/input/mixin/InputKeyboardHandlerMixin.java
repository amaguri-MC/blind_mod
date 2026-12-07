package amaguri.trio.operator.input.mixin;

import amaguri.trio.operator.input.InputCapture;
import amaguri.trio.operator.input.LocalBlock;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** capturing() 中のキーはローカルで処理しない（ESC・F11・自分のチャットを開くキーを除く）。キーボード係は取り込んで送る。 */
@Mixin(value = KeyboardHandler.class, priority = 100)
public abstract class InputKeyboardHandlerMixin {
	@Inject(method = "keyPress(JILnet/minecraft/client/input/KeyEvent;)V", at = @At("HEAD"), cancellable = true)
	private void trio$captureKey(long window, int action, KeyEvent event, CallbackInfo ci) {
		if (amaguri.trio.viewer.client.ViewerInject.injecting || !LocalBlock.blocking()) return;
		int key = event.key();
		// 自分のチャットを開くキー（マウス係: チャット/コマンドキー、キーボード係: 視点主が画面を開いていないときの Enter）
		if (!InputCapture.isKeyHeld(key) && LocalBlock.tryReserveChat(event, action)) { ci.cancel(); return; }
		if (LocalBlock.isKeyboard()) {
			boolean forwardedHeld = action == GLFW.GLFW_RELEASE && InputCapture.isKeyHeld(key);
			if (LocalBlock.keyPassesLocally(key) && !forwardedHeld) return;
			InputCapture.addKey(key, event.scancode(), action, event.modifiers());
			ci.cancel();
			return;
		}
		// マウス係: ESC と F11 以外のキーは何もしない
		if (!LocalBlock.keyPassesLocally(key)) ci.cancel();
	}

	@Inject(method = "charTyped(JLnet/minecraft/client/input/CharacterEvent;)V", at = @At("HEAD"), cancellable = true)
	private void trio$captureChar(long window, CharacterEvent event, CallbackInfo ci) {
		if (amaguri.trio.viewer.client.ViewerInject.injecting || !LocalBlock.blocking()) return;
		if (LocalBlock.isKeyboard() && !LocalBlock.chatPending()) InputCapture.addChar(event.codepoint());
		ci.cancel();
	}
}
