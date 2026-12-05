package amaguri.trio.select;

import amaguri.trio.common.TrioNet.OpenSelectPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/** /blind で OpenSelectPayload が届いたら役割選択画面を開く（BlindClient から init() を呼ぶ）。 */
public final class RoleSelect {
	private RoleSelect() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(OpenSelectPayload.TYPE, (payload, ctx) -> {
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> mc.gui.setScreen(new RoleSelectScreen()));
		});
	}
}
