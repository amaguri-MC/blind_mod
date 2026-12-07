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

	/**
	 * 操作役が自分のチャットを開く予約（コマンドを打てるように）。キーを押したフレームの末尾で開く
	 * （その場で開くと、同じキーの文字入力がチャット欄に入ってしまうため）。
	 */
	private static net.minecraft.client.gui.components.ChatComponent.ChatMethod pendingChat;

	/** keyPress 内から呼ぶ。マウス係・観察者: チャット/コマンドキー。キーボード係: 視点主が画面を開いていないときの Enter。開く予約をしたら true。 */
	public static boolean tryReserveChat(net.minecraft.client.input.KeyEvent event, int action) {
		var mc = net.minecraft.client.Minecraft.getInstance();
		int key = event.key();
		// 全員: コマンドキー（/）で自分のコマンド入力を開く。
		// キーボード係だけは、視点主が画面（チャット・看板など）を開いているときは "/" を文字として視点主へ送る。
		if (mc.options.keyCommand.matches(event) && !(isKeyboard() && escapeIsForwarded())) {
			if (action == GLFW.GLFW_PRESS) pendingChat = net.minecraft.client.gui.components.ChatComponent.ChatMethod.COMMAND;
			return true;
		}
		// キーボード係（2つ持ち含む）: 視点主が画面を開いていないときの Enter
		if (isKeyboard()) {
			if (!escapeIsForwarded() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
				if (action == GLFW.GLFW_PRESS) pendingChat = net.minecraft.client.gui.components.ChatComponent.ChatMethod.MESSAGE;
				return true;
			}
			return false;
		}
		// マウス係・観察者: チャットキー / コマンドキー
		if (isMouse() || OperatorState.isWatcher()) {
			if (mc.options.keyChat.matches(event)) { if (action == GLFW.GLFW_PRESS) pendingChat = net.minecraft.client.gui.components.ChatComponent.ChatMethod.MESSAGE; return true; }
		}
		return false;
	}

	/** 自分のチャットを開く予約中か（その間の文字入力は視点主へ送らない）。 */
	public static boolean chatPending() { return pendingChat != null; }

	/** 毎フレーム末尾（InputMinecraftMixin）で呼ぶ。 */
	public static void openPendingChat() {
		var m = pendingChat;
		if (m == null) return;
		pendingChat = null;
		var mc = net.minecraft.client.Minecraft.getInstance();
		if (blocking()) mc.gui.openChatScreen(m);
	}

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
