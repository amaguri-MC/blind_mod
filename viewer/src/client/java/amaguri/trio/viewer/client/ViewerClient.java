package amaguri.trio.viewer.client;

import amaguri.trio.common.TrioNet;
import amaguri.trio.common.TrioNet.KeyInputPayload;
import amaguri.trio.common.TrioNet.MouseInputPayload;
import amaguri.trio.common.TrioNet.StatusPayload;
import amaguri.trio.common.TrioNet.ViewerStatePayload;
import amaguri.trio.operator.OperatorState;
import amaguri.trio.viewer.client.mixin.KeyboardHandlerInvoker;
import amaguri.trio.viewer.client.mixin.MouseHandlerInvoker;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * 視点主クライアント。今の役が VIEWER のときだけ、本人の入力を止めて、届いた入力を本物の入力として流す。
 * Status の受信は OperatorClient が行う（OperatorState.status を読む）。
 */
public class ViewerClient implements ClientModInitializer {
	private static final String ROLE_SELECT_SCREEN = "amaguri.trio.select.RoleSelectScreen";
	private static final long ESC_HOLD_NANOS = 3_000_000_000L;

	// 注入で押しっぱなしのもの（メインスレッドだけで触る）
	private static final Map<Integer, Integer> heldKeys = new HashMap<>(); // key -> scancode
	private static final Set<Integer> heldButtons = new HashSet<>();
	/** 修飾キー判定用（描画・入力どちらもメインスレッド）。 */
	private static boolean unlockedByEscape = false;
	private static long escDownSince = 0L;
	private static boolean escToggled = false;
	/** 視点主が本物の入力（ESC・チャットキー）で開いた画面が続いている間 true。画面が null になったら下ろす。 */
	private static boolean realScreen = false;
	/** チャットキーが押された。次の tick の末尾で開く（同じキーの文字入力が入らないように遅らせる）。 */
	private static ChatComponent.ChatMethod pendingChat = null;

	// 仮想カーソル
	private static double vx, vy;
	private static boolean vInit = false;
	private static boolean lastGrabbed = false;

	// tick 比較
	private static boolean wasViewer = false;
	private static boolean lastSentScreenOpen = false;
	private static boolean lastMouseOnline = false;
	private static boolean lastKeyboardOnline = false;

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(MouseInputPayload.TYPE,
				(payload, ctx) -> ctx.client().execute(() -> injectMouse(ctx.client(), payload)));
		ClientPlayNetworking.registerGlobalReceiver(KeyInputPayload.TYPE,
				(payload, ctx) -> ctx.client().execute(() -> injectKeys(ctx.client(), payload)));

		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> resetAll());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> resetAll());
		ClientTickEvents.END_CLIENT_TICK.register(ViewerClient::tick);

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(TrioNet.NS, "viewer_hud"), ViewerClient::renderHud);
	}

	// ---- 状態判定 ----

	/** 今の役が視点主で、ワールドに入っているか。 */
	public static boolean viewerActive() {
		return OperatorState.isViewer() && !OperatorState.guessMode() && Minecraft.getInstance().level != null;
	}

	private static boolean roleSelectOpen() {
		Screen s = Minecraft.getInstance().gui.screen();
		return s != null && s.getClass().getName().equals(ROLE_SELECT_SCREEN);
	}

	/** 自分以外の操作役（マウス係・キーボード係）がオンラインで、ロックされうる状態。 */
	private static boolean lockable() {
		if (!viewerActive()) return false;
		StatusPayload s = OperatorState.status;
		if (s == null) return false;
		return (s.mouseOnline() && !OperatorState.isMouse()) || (s.keyboardOnline() && !OperatorState.isKeyboard());
	}

	private static boolean lockBase() {
		return lockable() && !unlockedByEscape && !realScreen && !roleSelectOpen();
	}

	/** 本物のマウスを止めるべきか（自分が MOUSE も持つなら止めない）。 */
	public static boolean lockedMouse() {
		return lockBase() && !OperatorState.isMouse();
	}

	/** 本物のキーボードを止めるべきか（自分が KEYBOARD も持つなら止めない）。 */
	public static boolean lockedKeyboard() {
		return lockBase() && !OperatorState.isKeyboard();
	}

	public static boolean isInjectedKeyHeld(int key) {
		return heldKeys.containsKey(key);
	}

	// ---- ESC 非常口 ----

	/** 本物の ESC のイベント（KeyboardHandler の Mixin から、注入中でないときに呼ばれる）。 */
	public static void onRealEscape(int action) {
		if (!lockable() || roleSelectOpen()) return;
		if (action == GLFW.GLFW_PRESS) {
			// ESC は常にバニラへ通す。画面を開く・閉じるので、本物の入力で開いた画面として扱う
			if (!unlockedByEscape) realScreen = true;
			if (escDownSince == 0L) { escDownSince = System.nanoTime(); escToggled = false; }
		} else if (action == GLFW.GLFW_RELEASE) {
			escDownSince = 0L;
			escToggled = false;
		}
	}

	/** ロック中の本物のチャットキー / コマンドキーなら true（イベントは止め、次の tick の末尾でチャットを開く）。 */
	public static boolean tryChatKey(KeyEvent event, int action) {
		if (action != GLFW.GLFW_PRESS || !lockedKeyboard()) return false;
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() != null) return false;
		if (mc.options.keyChat.matches(event)) { pendingChat = ChatComponent.ChatMethod.MESSAGE; return true; }
		if (mc.options.keyCommand.matches(event)) { pendingChat = ChatComponent.ChatMethod.COMMAND; return true; }
		return false;
	}

	private static void checkEscapeHold() {
		if (escDownSince != 0L && !escToggled && System.nanoTime() - escDownSince >= ESC_HOLD_NANOS) {
			escToggled = true;
			unlockedByEscape = !unlockedByEscape;
		}
	}

	// ---- tick ----

	private static void tick(Minecraft mc) {
		boolean viewer = viewerActive();
		if (!viewer) {
			if (wasViewer) {
				releaseAll(mc);
				unlockedByEscape = false;
				realScreen = false;
				pendingChat = null;
				escDownSince = 0L;
				vInit = false;
			}
			wasViewer = false;
			return;
		}
		if (!wasViewer) {
			lastSentScreenOpen = false;
			vInit = false;
			unlockedByEscape = false;
			escDownSince = 0L;
		}
		wasViewer = true;

		checkEscapeHold();
		if (realScreen && mc.gui.screen() == null) realScreen = false;
		if (pendingChat != null) {
			ChatComponent.ChatMethod m = pendingChat;
			pendingChat = null;
			if (mc.gui.screen() == null) {
				mc.gui.openChatScreen(m);
				realScreen = true;
			}
		}

		StatusPayload s = OperatorState.status;
		boolean mouseOnline = s != null && s.mouseOnline();
		boolean keyboardOnline = s != null && s.keyboardOnline();
		if (lastMouseOnline && !mouseOnline) releaseButtons(mc);
		if (lastKeyboardOnline && !keyboardOnline) releaseKeys(mc);
		lastMouseOnline = mouseOnline;
		lastKeyboardOnline = keyboardOnline;

		syncCursor(mc.mouseHandler);

		boolean open = mc.gui.screen() != null;
		if (open != lastSentScreenOpen) {
			lastSentScreenOpen = open;
			if (ClientPlayNetworking.canSend(ViewerStatePayload.TYPE)) ClientPlayNetworking.send(new ViewerStatePayload(open));
		}
	}

	private static void resetAll() {
		heldKeys.clear();
		heldButtons.clear();
		unlockedByEscape = false;
		realScreen = false;
		pendingChat = null;
		escDownSince = 0L;
		escToggled = false;
		vInit = false;
		wasViewer = false;
		lastSentScreenOpen = false;
		lastMouseOnline = false;
		lastKeyboardOnline = false;
	}

	// ---- 仮想カーソル ----

	private static void syncCursor(MouseHandler mh) {
		boolean grabbed = mh.isMouseGrabbed();
		if (!vInit || grabbed != lastGrabbed) {
			vx = mh.xpos();
			vy = mh.ypos();
			lastGrabbed = grabbed;
			vInit = true;
		}
	}

	// ---- 注入 ----

	private static void injectMouse(Minecraft mc, MouseInputPayload p) {
		if (!viewerActive()) return;
		MouseHandler mh = mc.mouseHandler;
		MouseHandlerInvoker inv = (MouseHandlerInvoker) (Object) mh;
		long w = mc.getWindow().handle();
		// 視点主が本物のマウスを使えるときもあるので、毎回いまの位置から始める
		vx = mh.xpos();
		vy = mh.ypos();
		lastGrabbed = mh.isMouseGrabbed();
		vInit = true;
		ViewerInject.injecting = true;
		try {
			if (p.dx() != 0f || p.dy() != 0f) {
				vx += p.dx();
				vy += p.dy();
				boolean grabbed = mh.isMouseGrabbed();
				if (!grabbed) {
					vx = Math.max(0.0, Math.min(vx, Math.max(0, mc.getWindow().getScreenWidth() - 1)));
					vy = Math.max(0.0, Math.min(vy, Math.max(0, mc.getWindow().getScreenHeight() - 1)));
				}
				inv.trio$onMove(w, vx, vy);
				if (!grabbed) GLFW.glfwSetCursorPos(w, vx, vy);
			}
			int n = Math.min(p.buttons().length, Math.min(p.actions().length, p.mods().length));
			for (int i = 0; i < n; i++) {
				int b = p.buttons()[i];
				int a = p.actions()[i];
				if (a == GLFW.GLFW_PRESS) heldButtons.add(b); else heldButtons.remove(b);
				inv.trio$onButton(w, new MouseButtonInfo(b, p.mods()[i]), a);
			}
			if (p.scrollX() != 0f || p.scrollY() != 0f) inv.trio$onScroll(w, p.scrollX(), p.scrollY());
		} finally {
			ViewerInject.injecting = false;
		}
		syncCursor(mh);
	}

	private static void injectKeys(Minecraft mc, KeyInputPayload p) {
		if (!viewerActive()) return;
		KeyboardHandlerInvoker inv = (KeyboardHandlerInvoker) (Object) mc.keyboardHandler;
		long w = mc.getWindow().handle();
		ViewerInject.injecting = true;
		try {
			int n = Math.min(Math.min(p.keys().length, p.scancodes().length), Math.min(p.actions().length, p.mods().length));
			for (int i = 0; i < n; i++) {
				int key = p.keys()[i];
				int a = p.actions()[i];
				if (a == GLFW.GLFW_RELEASE) heldKeys.remove(key); else heldKeys.put(key, p.scancodes()[i]);
				inv.trio$keyPress(w, a, new KeyEvent(key, p.scancodes()[i], p.mods()[i]));
			}
			for (int cp : p.chars()) inv.trio$charTyped(w, new CharacterEvent(cp));
		} finally {
			ViewerInject.injecting = false;
		}
	}

	// ---- 解放 ----

	private static void releaseAll(Minecraft mc) {
		releaseButtons(mc);
		releaseKeys(mc);
	}

	private static void releaseButtons(Minecraft mc) {
		if (heldButtons.isEmpty()) return;
		Set<Integer> copy = new HashSet<>(heldButtons);
		heldButtons.clear();
		if (mc.level == null) return;
		MouseHandlerInvoker inv = (MouseHandlerInvoker) (Object) mc.mouseHandler;
		long w = mc.getWindow().handle();
		ViewerInject.injecting = true;
		try {
			for (int b : copy) inv.trio$onButton(w, new MouseButtonInfo(b, 0), GLFW.GLFW_RELEASE);
		} finally {
			ViewerInject.injecting = false;
		}
	}

	private static void releaseKeys(Minecraft mc) {
		if (heldKeys.isEmpty()) return;
		Map<Integer, Integer> copy = new HashMap<>(heldKeys);
		heldKeys.clear();
		if (mc.level == null) return;
		KeyboardHandlerInvoker inv = (KeyboardHandlerInvoker) (Object) mc.keyboardHandler;
		long w = mc.getWindow().handle();
		ViewerInject.injecting = true;
		try {
			for (Map.Entry<Integer, Integer> e : copy.entrySet())
				inv.trio$keyPress(w, GLFW.GLFW_RELEASE, new KeyEvent(e.getKey(), e.getValue(), 0));
		} finally {
			ViewerInject.injecting = false;
		}
	}

	// ---- HUD ----

	private static void renderHud(GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker dt) {
		Minecraft mc = Minecraft.getInstance();
		StatusPayload s = OperatorState.status;
		if (s == null || mc.level == null) return;
		if (OperatorState.isViewer() && OperatorState.guessMode()) {
			String t = "当てっこ中: 演者 / 持ち物 " + (s.showItems() ? "表示" : "非表示");
			g.text(mc.font, t, g.guiWidth() - mc.font.width(t) - 4, 3, 0xCCFFFFFF, true);
			return;
		}
		if (!viewerActive()) return;
		String[] lines = new String[3];
		int n = 0;
		lines[n++] = "マウス係: " + (s.mouseOnline() ? s.mouseName() : "未接続");
		lines[n++] = "キーボード係: " + (s.keyboardOnline() ? s.keyboardName() : "未接続");
		if (unlockedByEscape && (s.mouseOnline() || s.keyboardOnline()))
			lines[n++] = "⚠ ロック解除中（ESC長押しで戻す）";
		int y = 3;
		for (int i = 0; i < n; i++) {
			int x = g.guiWidth() - mc.font.width(lines[i]) - 4;
			boolean warn = i == 2;
			g.text(mc.font, lines[i], x, y, warn ? 0xFFFFCC55 : 0xCCFFFFFF, true);
			y += mc.font.lineHeight + 1;
		}
	}
}
