package amaguri.trio.operator;

import amaguri.trio.common.Role;
import amaguri.trio.common.TrioNet.StatusPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * クライアントの共有状態（司令塔所有）。今の役はサーバーの StatusPayload.yourRole だけで決まり、
 * /blind の選択画面でいつでも変わる。全ての処理は毎回 role() / is*() で判定すること（起動時に決め打ちしない）。
 */
public final class OperatorState {
	private OperatorState() {}

	/** サーバーから届いた最新の状況。未受信・切断後は null。 */
	public static volatile StatusPayload status;

	/** 今の自分の役。役なし・未受信は null。 */
	public static Role role() {
		StatusPayload s = status;
		return s == null ? null : s.role();
	}

	public static boolean isViewer() { return role() == Role.VIEWER; }
	public static boolean isMouse() { return role() == Role.MOUSE; }
	public static boolean isKeyboard() { return role() == Role.KEYBOARD; }
	public static boolean isWatcher() { return role() == Role.WATCHER; }

	/** 当てっこモード中か。 */
	public static boolean guessMode() {
		StatusPayload s = status;
		return s != null && s.mode() == amaguri.trio.common.TrioNet.MODE_GUESS;
	}

	/** 観察者に演者の持ち物を見せるか（3人分業モードでは常に true）。 */
	public static boolean showItems() {
		StatusPayload s = status;
		return s == null || s.showItems();
	}

	/** 互換用: 今の役（旧名）。 */
	public static Role myRole() { return role(); }

	/** ワールドに入っていて、真っ暗な見下ろし画面を出すべきか（MOUSE / KEYBOARD / WATCHER）。 */
	public static boolean active() {
		Minecraft mc = Minecraft.getInstance();
		Role r = role();
		return (r == Role.MOUSE || r == Role.KEYBOARD || r == Role.WATCHER) && mc.level != null && mc.player != null;
	}

	/** 真っ暗画面中で、ローカルな Screen が開いていない＝自分の観戦者キャラを動かさないよう入力を止めるべきか（観察者も含む）。 */
	public static boolean blocking() {
		return active() && Minecraft.getInstance().gui.screen() == null;
	}

	/** 操作役（MOUSE/KEYBOARD）で blocking() ＝入力を視点主へ送ってよい状態か。観察者は送らない。 */
	public static boolean capturing() {
		Role r = role();
		return blocking() && (r == Role.MOUSE || r == Role.KEYBOARD);
	}

	/**
	 * 当てっこモードのリプレイ再生中、演者の代わりに映す実体（クライアントだけの偽プレイヤー）。再生していなければ null。
	 * これが入っている間は viewerEntity() がこれを返すので、見下ろしカメラ・描画対象・光・持ち物の非表示がそのまま偽プレイヤーに効く。
	 */
	public static volatile Entity focusOverride;

	/** 視点主（当てっこモードでは演者。リプレイ再生中はその偽プレイヤー）の実体（読み込まれていなければ null）。 */
	public static Entity viewerEntity() {
		Entity o = focusOverride;
		if (o != null) return o;
		Minecraft mc = Minecraft.getInstance();
		StatusPayload s = status;
		if (mc.level == null || s == null || s.viewerEntityId() < 0) return null;
		return mc.level.getEntity(s.viewerEntityId());
	}
}
