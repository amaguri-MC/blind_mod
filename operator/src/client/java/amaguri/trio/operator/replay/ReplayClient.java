package amaguri.trio.operator.replay;

import amaguri.trio.common.TrioNet;
import amaguri.trio.common.TrioNet.EquipChange;
import amaguri.trio.common.TrioNet.Frame;
import amaguri.trio.common.TrioNet.GuessPlayPayload;
import amaguri.trio.common.TrioNet.GuessReplayPayload;
import amaguri.trio.common.TrioNet.StatusPayload;
import amaguri.trio.operator.OperatorState;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * 当てっこモードのリプレイ再生（観察者クライアント）。担当E。BlindClient から init() を1回呼ぶ。
 * 観察者（OperatorState.isWatcher() かつ当てっこモード）のときだけ動き、それ以外になったら即座に停止して片付ける。
 */
public final class ReplayClient {
	private ReplayClient() {}

	/** 最後のフレームの後に止めておく tick 数（1秒）。 */
	private static final int HOLD_TICKS = 20;

	// ---- 保存した録画 ----
	private static GuessReplayPayload replay;
	private static List<EquipChange> equips = List.of();   // tick 順

	// ---- 再生状態 ----
	private static ReplayPlayer fake;
	private static ClientLevel fakeLevel;
	private static Vec3 base = Vec3.ZERO;
	private static int playTick;       // 次に反映するフレーム番号
	private static int holdTicks;      // 最後のフレーム後の待ち
	private static int equipIdx;
	private static boolean startRequested;
	private static boolean rWasDown;
	private static int nextFakeId = -100000;

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(GuessReplayPayload.TYPE,
				(payload, ctx) -> ctx.client().execute(() -> onReplay(payload)));
		ClientPlayNetworking.registerGlobalReceiver(GuessPlayPayload.TYPE,
				(payload, ctx) -> ctx.client().execute(ReplayClient::onPlay));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> hardReset());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> hardReset());
		ClientTickEvents.END_CLIENT_TICK.register(ReplayClient::tick);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(TrioNet.NS, "replay_hud"), ReplayClient::renderHud);
	}

	// ---- 受信 ----

	private static void onReplay(GuessReplayPayload p) {
		stopPlayback();
		replay = p;
		List<EquipChange> sorted = new ArrayList<>(p.equips());
		sorted.sort(Comparator.comparingInt(EquipChange::tick));   // 安定ソート（同tickは受信順）
		equips = sorted;
		startRequested = true;   // 受け取ったら自動で1回再生
	}

	private static void onPlay() {
		if (replay != null) startRequested = true;
	}

	// ---- 状態判定 ----

	private static boolean watching(Minecraft mc) {
		return OperatorState.isWatcher() && OperatorState.guessMode() && mc.level != null && mc.player != null;
	}

	private static boolean playing() {
		return fake != null;
	}

	/** 全て捨てる（接続の出入り）。 */
	private static void hardReset() {
		stopPlayback();
		replay = null;
		equips = List.of();
		startRequested = false;
		rWasDown = false;
	}

	// ---- 毎tick ----

	private static void tick(Minecraft mc) {
		if (!watching(mc)) {
			stopPlayback();
			startRequested = false;
			rWasDown = false;
			// 当てっこが終わったと分かったら録画も捨てる（status 未受信の間は残す）
			StatusPayload s = OperatorState.status;
			if (s != null && s.mode() != TrioNet.MODE_GUESS) { replay = null; equips = List.of(); }
			return;
		}

		// ディメンション移動・ワールド入れ替え・外部要因で偽プレイヤーが消えた
		if (fake != null && (mc.level != fakeLevel || fake.isRemoved())) stopPlayback();

		// R キー（押した瞬間）。画面が開いている間（チャット等）は無視
		boolean down = mc.gui.screen() == null
				&& GLFW.glfwGetKey(mc.getWindow().handle(), GLFW.GLFW_KEY_R) == GLFW.GLFW_PRESS;
		if (down && !rWasDown && replay != null) startRequested = true;
		rWasDown = down;

		if (startRequested) {
			startRequested = false;
			if (replay != null) startPlayback(mc);
		}

		if (fake == null) return;
		advance(mc);
	}

	private static void startPlayback(Minecraft mc) {
		stopPlayback();
		GuessReplayPayload r = replay;
		if (r == null || r.frames().isEmpty() || mc.level == null) return;

		// 基準点 = 再生開始時の本物の演者の位置。無ければカメラ位置
		Vec3 b = null;
		StatusPayload s = OperatorState.status;
		if (s != null && s.viewerEntityId() >= 0) {
			Entity actor = mc.level.getEntity(s.viewerEntityId());
			if (actor != null && !(actor instanceof ReplayPlayer)) b = actor.position();
		}
		if (b == null) b = mc.gameRenderer.mainCamera().position();
		base = b;

		// スキンは演者の UUID で ClientPacketListener のプレイヤー情報から。偽プレイヤー自身の UUID は別（重複回避）
		GameProfile profile = new GameProfile(UUID.randomUUID(), r.actorName());
		ReplayPlayer fp = new ReplayPlayer(mc.level, profile, r.actorUuid());
		fp.setId(nextFakeId--);
		if (nextFakeId < -2_000_000_000) nextFakeId = -100000;

		equipIdx = 0;
		applyEquips(fp, 0);                         // tick 0 の初期装備
		Frame f0 = r.frames().get(0);
		fp.apply(f0, base, true);
		mc.level.addEntity(fp);

		fake = fp;
		fakeLevel = mc.level;
		playTick = 1;     // フレーム0は反映済み
		holdTicks = 0;
		OperatorState.focusOverride = fp;
	}

	private static void advance(Minecraft mc) {
		GuessReplayPayload r = replay;
		if (r == null) { stopPlayback(); return; }
		int n = r.frames().size();
		if (playTick < n) {
			applyEquips(fake, playTick);
			fake.apply(r.frames().get(playTick), base, false);
			playTick++;
		} else {
			// 最後のフレームの後は1秒止める
			if (++holdTicks > HOLD_TICKS) stopPlayback();
		}
	}

	/** tick 以前の未適用の装備変化を全部反映する。 */
	private static void applyEquips(ReplayPlayer p, int tick) {
		EquipmentSlot[] slots = EquipmentSlot.values();
		boolean changed = false;
		while (equipIdx < equips.size() && equips.get(equipIdx).tick() <= tick) {
			EquipChange c = equips.get(equipIdx++);
			if (c.slot() < 0 || c.slot() >= slots.length) continue;
			p.setItemSlot(slots[c.slot()], c.stack().copy());
			changed = true;
		}
		if (changed && p.isUsingItem()) p.stopUsing();   // 持ち替えたら使用中の見た目を捨てる（次tickで付け直す）
	}

	/** 再生を止めて偽プレイヤーを取り除く。focusOverride は（自分のものなら）必ず null に戻す。 */
	private static void stopPlayback() {
		ReplayPlayer fp = fake;
		fake = null;
		if (fp != null) {
			if (OperatorState.focusOverride == fp) OperatorState.focusOverride = null;
			try {
				Minecraft mc = Minecraft.getInstance();
				if (!fp.isRemoved()) {
					if (mc.level != null && mc.level == fakeLevel) {
						mc.level.removeEntity(fp.getId(), Entity.RemovalReason.DISCARDED);
					}
					if (!fp.isRemoved()) fp.discard();
				}
			} catch (RuntimeException ignored) {
				// 片付け中の例外で focusOverride が残らないよう握りつぶす（下で null 済み）
			}
		}
		fakeLevel = null;
		playTick = 0;
		holdTicks = 0;
		equipIdx = 0;
		// 念のため: 偽プレイヤーが入っていたら外す
		if (OperatorState.focusOverride instanceof ReplayPlayer) OperatorState.focusOverride = null;
	}

	// ---- HUD ----

	private static void renderHud(GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker dt) {
		Minecraft mc = Minecraft.getInstance();
		if (!watching(mc) || !OperatorState.active()) return;
		StatusPayload s = OperatorState.status;
		GuessReplayPayload r = replay;
		List<String> lines = new ArrayList<>(2);
		double total = r == null ? 0.0 : r.frames().size() / 20.0;
		if (playing() && r != null) {
			double cur = Math.min(total, Math.max(0, playTick) / 20.0);
			lines.add(String.format(Locale.ROOT, "▶ リプレイ %.1f / %.1f 秒　マウスで角度・ホイールで距離", cur, total));
		} else {
			if (r != null && !r.frames().isEmpty())
				lines.add(String.format(Locale.ROOT, "R でリプレイ（%.1f 秒）", total));
			if (s != null && s.recording()) lines.add("● 出題者が録画中…");
		}
		int y = g.guiHeight() - 14 - (lines.size() - 1) * (mc.font.lineHeight + 2);
		for (String line : lines) {
			int x = (g.guiWidth() - mc.font.width(line)) / 2;
			g.text(mc.font, line, x, y, 0xFFE0E0E0, true);
			y += mc.font.lineHeight + 2;
		}
	}
}
