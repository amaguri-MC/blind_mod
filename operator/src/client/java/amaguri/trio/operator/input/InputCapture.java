package amaguri.trio.operator.input;

import amaguri.trio.common.Role;
import amaguri.trio.common.TrioNet;
import amaguri.trio.operator.OperatorState;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** 取り込んだ入力を貯めて、最短 1/60 秒ごとに TrioNet の payload で送る（メインスレッド専用）。 */
public final class InputCapture {
	private InputCapture() {}

	private static final long MIN_INTERVAL_NANOS = 1_000_000_000L / 60L;
	private static long lastSend = 0L;
	private static boolean wasCapturing = false;
	/** 前フレームの操作役ビット（bit0=MOUSE, bit1=KEYBOARD）。2つ持ちでは両方立つ。 */
	private static int prevMask = 0;

	// マウス
	private static double dx, dy, scrollX, scrollY;
	private static final List<int[]> buttonEvents = new ArrayList<>(); // {button, action, mods}
	private static final Map<Integer, Integer> heldButtons = new LinkedHashMap<>(); // button -> mods

	// キーボード
	private static final List<int[]> keyEvents = new ArrayList<>(); // {key, scancode, action, mods}
	private static final List<Integer> chars = new ArrayList<>();
	private static final Map<Integer, Integer> heldKeys = new LinkedHashMap<>(); // key -> scancode

	public static void reset() {
		dx = dy = scrollX = scrollY = 0;
		buttonEvents.clear();
		heldButtons.clear();
		keyEvents.clear();
		chars.clear();
		heldKeys.clear();
		wasCapturing = false;
	}

	// ---- 記録 ----

	public static void addMouseMove(double ddx, double ddy) {
		dx += ddx;
		dy += ddy;
	}

	public static void addMouseButton(int button, int action, int mods) {
		buttonEvents.add(new int[] {button, action, mods});
		if (action == GLFW.GLFW_PRESS) heldButtons.put(button, mods);
		else if (action == GLFW.GLFW_RELEASE) heldButtons.remove(button);
	}

	public static void addScroll(double sx, double sy) {
		scrollX += sx;
		scrollY += sy;
	}

	public static void addKey(int key, int scancode, int action, int mods) {
		keyEvents.add(new int[] {key, scancode, action, mods});
		if (action == GLFW.GLFW_PRESS) heldKeys.put(key, scancode);
		else if (action == GLFW.GLFW_RELEASE) heldKeys.remove(key);
	}

	public static void addChar(int codepoint) {
		chars.add(codepoint);
	}

	public static boolean isKeyHeld(int key) {
		return heldKeys.containsKey(key);
	}

	// ---- 毎フレーム ----

	public static void frame() {
		Minecraft mc = Minecraft.getInstance();
		int mask = (OperatorState.isMouse() ? 1 : 0) | (OperatorState.isKeyboard() ? 2 : 0);
		boolean capturing = OperatorState.capturing();

		// 役が変わった: 前の役の押しっぱなしを離して送ってから止める
		if (mask != prevMask) {
			if (hasHeld()) {
				releaseAllHeld();
				long t = System.nanoTime();
				if ((prevMask & 1) != 0) send(Role.MOUSE, t);
				if ((prevMask & 2) != 0) send(Role.KEYBOARD, t);
			}
			reset();
			prevMask = mask;
			return;
		}

		// ローカル Screen を開いた瞬間・フォーカス喪失: 押しっぱなしを全部離す
		if ((!capturing && hasHeld()) || (mc.level != null && !mc.isWindowActive() && hasHeld())) releaseAllHeld();
		if (capturing && !wasCapturing) KeyMapping.releaseAll(); // ローカルのキー状態を残さない
		wasCapturing = capturing;

		if (mask == 0) return;
		long now = System.nanoTime();
		if (now - lastSend < MIN_INTERVAL_NANOS) return;
		if ((mask & 1) != 0) send(Role.MOUSE, now);
		if ((mask & 2) != 0) send(Role.KEYBOARD, now);
	}

	private static void send(Role role, long now) {
		if (role == Role.MOUSE) {
			if (dx == 0 && dy == 0 && scrollX == 0 && scrollY == 0 && buttonEvents.isEmpty()) return;
			if (!ClientPlayNetworking.canSend(TrioNet.MouseInputPayload.TYPE)) { clearMouse(); return; }
			int n = buttonEvents.size();
			int[] b = new int[n], a = new int[n], m = new int[n];
			for (int i = 0; i < n; i++) {
				int[] e = buttonEvents.get(i);
				b[i] = e[0]; a[i] = e[1]; m[i] = e[2];
			}
			// 独自の感度: 視点主が画面を開いていればカーソル用、なければ視点用の倍率を掛けて送る
			var st = OperatorState.status;
			double mul = (st != null && st.viewerScreenOpen()) ? amaguri.trio.client.BlindConfig.cursorSens
					: amaguri.trio.client.BlindConfig.viewSens;
			ClientPlayNetworking.send(new TrioNet.MouseInputPayload((float) (dx * mul), (float) (dy * mul), b, a, m,
					(float) scrollX, (float) scrollY));
			clearMouse();
			lastSend = now;
		} else if (role == Role.KEYBOARD) {
			if (keyEvents.isEmpty() && chars.isEmpty()) return;
			if (!ClientPlayNetworking.canSend(TrioNet.KeyInputPayload.TYPE)) { clearKeys(); return; }
			int n = keyEvents.size();
			int[] k = new int[n], s = new int[n], a = new int[n], m = new int[n];
			for (int i = 0; i < n; i++) {
				int[] e = keyEvents.get(i);
				k[i] = e[0]; s[i] = e[1]; a[i] = e[2]; m[i] = e[3];
			}
			int[] c = new int[chars.size()];
			for (int i = 0; i < c.length; i++) c[i] = chars.get(i);
			ClientPlayNetworking.send(new TrioNet.KeyInputPayload(k, s, a, m, c));
			clearKeys();
			lastSend = now;
		}
	}

	private static boolean hasHeld() {
		return !heldButtons.isEmpty() || !heldKeys.isEmpty();
	}

	private static void releaseAllHeld() {
		for (Map.Entry<Integer, Integer> e : new ArrayList<>(heldButtons.entrySet())) {
			addMouseButton(e.getKey(), GLFW.GLFW_RELEASE, e.getValue());
		}
		for (Map.Entry<Integer, Integer> e : new ArrayList<>(heldKeys.entrySet())) {
			addKey(e.getKey(), e.getValue(), GLFW.GLFW_RELEASE, 0);
		}
	}

	private static void clearMouse() {
		dx = dy = scrollX = scrollY = 0;
		buttonEvents.clear();
	}

	private static void clearKeys() {
		keyEvents.clear();
		chars.clear();
	}
}
