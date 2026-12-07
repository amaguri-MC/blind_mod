package amaguri.trio.operator.view;

import amaguri.trio.common.Role;
import amaguri.trio.common.TrioNet.StatusPayload;
import amaguri.trio.operator.OperatorState;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** 操作役の画面（真っ黒な空間に視点主だけを見下ろす）。すべて OperatorState.active() のときだけ働く。 */
public final class OperatorView {
	private OperatorView() {}

	public static final float PITCH = 70f;
	public static final double HEIGHT = 7.0;
	/** 視点主の体の中心あたり（足元からの高さ）。 */
	private static final double FOCUS_Y = 0.9;
	/** 発光色: 完全な光（空 15・ブロック 15）。 */
	public static final int FULL_BRIGHT = 0xF000F0;

	private static float smoothYaw = 0f;
	private static boolean hasYaw = false;
	private static long lastNanos = 0L;

	public interface CameraSetter { void set(Vec3 pos, float yaw, float pitch); }

	// ---- リプレイ中の回り込みカメラ（観察者がマウスで角度、ホイールで距離を変える） ----
	private static boolean orbiting = false;
	private static float orbitYaw = 0f, orbitPitch = PITCH;
	private static double orbitDist = HEIGHT / Math.sin(Math.toRadians(PITCH));

	/** 観察者がリプレイを見ている最中か（マウスで角度を変えられる）。 */
	public static boolean orbitEnabled() {
		return OperatorState.active() && OperatorState.isWatcher() && OperatorState.focusOverride != null;
	}

	/** マウス移動量（MouseHandler の accumulatedDX/DY）を角度に足す。 */
	public static void addOrbit(double dx, double dy) {
		if (!orbitEnabled()) return;
		double s = Minecraft.getInstance().options.sensitivity().get() * 0.6 + 0.2;
		double k = s * s * s * 8.0 * 0.15;
		orbitYaw += (float) (dx * k);
		orbitPitch = Mth.clamp(orbitPitch + (float) (dy * k), -10f, 89f);
	}

	/** ホイールで距離を変える（上=近づく）。 */
	public static void addZoom(double wheel) {
		if (!orbitEnabled()) return;
		orbitDist = Mth.clamp(orbitDist - wheel * 0.8, 2.0, 24.0);
	}

	public static void init() {
		// バニラ HUD は active() のときだけ描かない（役なし・視点主のときは元のまま）。チャットだけ残す。
		Identifier[] vanilla = {
				VanillaHudElements.MISC_OVERLAYS, VanillaHudElements.CROSSHAIR, VanillaHudElements.SPECTATOR_MENU,
				VanillaHudElements.HOTBAR, VanillaHudElements.ARMOR_BAR, VanillaHudElements.HEALTH_BAR,
				VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH,
				VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.HELD_ITEM_TOOLTIP,
				VanillaHudElements.SPECTATOR_TOOLTIP, VanillaHudElements.MOB_EFFECTS, VanillaHudElements.BOSS_BAR,
				VanillaHudElements.SLEEP, VanillaHudElements.DEMO_TIMER, VanillaHudElements.SCOREBOARD,
				VanillaHudElements.OVERLAY_MESSAGE, VanillaHudElements.TITLE_AND_SUBTITLE,
				VanillaHudElements.PLAYER_LIST, VanillaHudElements.SUBTITLES
		};
		for (Identifier id : vanilla) {
			HudElementRegistry.replaceElement(id, original -> (graphics, delta) -> {
				if (!OperatorState.active()) original.extractRenderState(graphics, delta);
			});
		}
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("blind_trio", "operator_status"),
				(graphics, delta) -> {
					if (OperatorState.active()) drawStatus(graphics);
				});
	}

	// ---- カメラ ----

	/** Camera.update の最後から毎フレーム呼ぶ。active() でなければ何もしない（状態も捨てる）。 */
	public static void onCameraUpdate(Camera cam, float partial, CameraSetter setter) {
		if (!OperatorState.active()) { hasYaw = false; lastNanos = 0L; return; }
		Minecraft mc = Minecraft.getInstance();
		Entity e = OperatorState.viewerEntity();
		if (e == null) e = cam.entity();
		if (e == null) e = mc.player;
		if (e == null) return;

		Vec3 p = e.getPosition(partial);
		Vec3 focus = new Vec3(p.x, p.y + FOCUS_Y, p.z);
		float targetYaw;
		if (e instanceof LivingEntity le) targetYaw = Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot);
		else targetYaw = e.getYRot();

		long now = System.nanoTime();
		double dt = lastNanos == 0L ? 0.016 : Math.min(0.25, (now - lastNanos) / 1.0e9);
		lastNanos = now;
		if (!hasYaw) { smoothYaw = targetYaw; hasYaw = true; }
		else smoothYaw += Mth.wrapDegrees(targetYaw - smoothYaw) * (float) (1.0 - Math.exp(-dt * 8.0));

		if (orbitEnabled()) {
			// リプレイ中: 観察者のマウスで回り込む（開始時は今の見下ろしの角度から）
			if (!orbiting) {
				orbiting = true;
				orbitYaw = smoothYaw; orbitPitch = PITCH;
				orbitDist = HEIGHT / Math.sin(Math.toRadians(PITCH));
			}
			double oy = Math.toRadians(orbitYaw), op = Math.toRadians(orbitPitch);
			double ox = -Math.sin(oy) * Math.cos(op), oyv = -Math.sin(op), oz = Math.cos(oy) * Math.cos(op);
			setter.set(new Vec3(focus.x - ox * orbitDist, focus.y - oyv * orbitDist, focus.z - oz * orbitDist),
					orbitYaw, orbitPitch);
			return;
		}
		orbiting = false;

		double yaw = Math.toRadians(smoothYaw), pitch = Math.toRadians(PITCH);
		// MC の向きベクトル。カメラは注視点から前方ベクトルの逆へ下がる＝高さ HEIGHT・少し後ろ
		double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
		double dist = HEIGHT / Math.sin(pitch);
		Vec3 camPos = new Vec3(focus.x - fx * dist, focus.y - fy * dist, focus.z - fz * dist);
		setter.set(camPos, smoothYaw, PITCH);
	}

	/** 光レベル最大で描くべき実体か（視点主だけ）。 */
	public static boolean isViewer(Entity e) {
		return e != null && e == OperatorState.viewerEntity();
	}

	// ---- HUD ----

	private static void drawStatus(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		Role me = OperatorState.role();
		StatusPayload s = OperatorState.status;
		int gray = 0xFFB8B8B8, white = 0xFFE8E8E8;
		int x = 4, y = 4;
		g.text(font, Component.literal("あなた: " + OperatorState.rolesLabel()), x, y, white, false);
		y += 10;
		if (me == Role.WATCHER) {
			String actor = (s == null || s.viewerName().isEmpty()) ? "未接続" : s.viewerName();
			g.text(font, Component.literal("演者: " + actor), x, y, gray, false);
			y += 10;
			g.text(font, Component.literal("持ち物: " + (OperatorState.showItems() ? "表示" : "非表示")), x, y, gray, false);
		} else {
			String viewer = (s == null || s.viewerName().isEmpty()) ? "未接続" : s.viewerName();
			g.text(font, Component.literal("視点主: " + viewer), x, y, gray, false);
			y += 10;
			if (s != null && !OperatorState.guessMode() && !(OperatorState.isMouse() && OperatorState.isKeyboard())) {
				boolean partnerOnline = me == Role.MOUSE ? s.keyboardOnline() : s.mouseOnline();
				String partnerRole = me == Role.MOUSE ? Role.KEYBOARD.jaName : Role.MOUSE.jaName;
				String partnerName = me == Role.MOUSE ? s.keyboardName() : s.mouseName();
				g.text(font, Component.literal("相方(" + partnerRole + "): " + (partnerOnline ? partnerName : "未接続")),
						x, y, gray, false);
			}
		}
		if (OperatorState.viewerEntity() == null) {
			g.centeredText(font, Component.literal((me == Role.WATCHER ? "演者を待っています…" : "視点主を待っています…")), g.guiWidth() / 2, g.guiHeight() / 2, white);
		}
	}
}
