package amaguri.trio.operator.input;

import amaguri.trio.operator.OperatorState;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import org.lwjgl.glfw.GLFW;

/** 操作役の自分のキャラ・ローカル操作を止めるための判定（Mixin から使う）。 */
public final class LocalBlock {
	private LocalBlock() {}

	public static void init() {
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> InputCapture.reset());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> InputCapture.reset());
	}

	/** 自分の入力を無効にして視点主へ送る状態か。 */
	public static boolean blocking() {
		return OperatorState.blocking();
	}

	public static boolean isMouse() { return OperatorState.isMouse(); }

	public static boolean isKeyboard() { return OperatorState.isKeyboard(); }

	/** キーボード係の ESC: 視点主が Screen を開いているなら送るだけでローカルでは何もしない。 */
	public static boolean escapeIsForwarded() {
		var s = OperatorState.status;
		return isKeyboard() && s != null && s.viewerScreenOpen();
	}

	/** capturing() 中でもローカルで普通に処理するキーか（ESC のローカル処理・F11）。 */
	public static boolean keyPassesLocally(int key) {
		if (key == GLFW.GLFW_KEY_F11) return true;
		if (key == GLFW.GLFW_KEY_ESCAPE) return !escapeIsForwarded();
		return false;
	}
}
