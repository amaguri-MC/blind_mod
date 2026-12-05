package amaguri.trio;

import amaguri.trio.common.TrioNet;
import amaguri.trio.viewer.server.Relay;
import net.fabricmc.api.ModInitializer;

/** 通信の型を登録し、サーバー側の中継（役割・/blind・転送）を起動する（司令塔所有）。 */
public class BlindMod implements ModInitializer {
	@Override public void onInitialize() {
		TrioNet.registerTypes();
		Relay.init(); // 担当A
	}
}
