package amaguri.trio.client;

import amaguri.trio.keyboard.client.KeyboardClient;
import amaguri.trio.mouse.client.MouseClient;
import amaguri.trio.operator.OperatorClient;
import amaguri.trio.operator.replay.ReplayClient;
import amaguri.trio.select.RoleSelect;
import amaguri.trio.viewer.client.ViewerClient;
import net.fabricmc.api.ClientModInitializer;

/** クライアントの入口（司令塔所有）。全役の処理を登録し、それぞれ「今の役」で動くかを判定する。 */
public class BlindClient implements ClientModInitializer {
	@Override public void onInitializeClient() {
		BlindConfig.load();             // 独自設定（マウス係の感度）
		OperatorClient.init();          // Status の受信（今の役）・操作役の画面と入力の共通部
		new ViewerClient().onInitializeClient(); // 担当A（今の役が VIEWER のときだけ動く）
		MouseClient.init();             // 担当C（今の役が MOUSE のときだけ動く）
		KeyboardClient.init();          // 担当C（今の役が KEYBOARD のときだけ動く）
		RoleSelect.init();              // 担当D（/blind の選択画面）
		ReplayClient.init();            // 担当E（当てっこのリプレイ。観察者のときだけ）
	}
}
