package amaguri.trio.operator;

import amaguri.trio.common.TrioNet;
import amaguri.trio.operator.input.LocalBlock;
import amaguri.trio.operator.view.OperatorView;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** Status の受信と操作役共通部の登録（司令塔所有）。BlindClient から1回呼ぶ。 */
public final class OperatorClient {
	private OperatorClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(TrioNet.StatusPayload.TYPE,
				(payload, ctx) -> OperatorState.status = payload);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> OperatorState.status = null);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> OperatorState.status = null);
		OperatorView.init();   // 担当B: 見下ろし・真っ暗・HUD（active() のときだけ）
		LocalBlock.init();     // 担当C: 自分のキャラを動かさない・ESC の扱い（capturing() のときだけ）
	}
}
