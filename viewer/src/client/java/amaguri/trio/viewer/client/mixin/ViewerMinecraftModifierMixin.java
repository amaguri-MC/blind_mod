package amaguri.trio.viewer.client.mixin;

import amaguri.trio.viewer.client.ViewerClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.InputQuirks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shift / Ctrl / Alt の判定にも、キーボード係が押している修飾キーを反映する。 */
@Mixin(Minecraft.class)
public abstract class ViewerMinecraftModifierMixin {
	@Inject(method = "hasShiftDown()Z", at = @At("RETURN"), cancellable = true)
	private void trio$viewerShift(CallbackInfoReturnable<Boolean> cir) {
		if (ViewerClient.viewerActive() && (ViewerClient.isInjectedKeyHeld(340) || ViewerClient.isInjectedKeyHeld(344)))
			cir.setReturnValue(true);
	}

	@Inject(method = "hasControlDown()Z", at = @At("RETURN"), cancellable = true)
	private void trio$viewerControl(CallbackInfoReturnable<Boolean> cir) {
		if (!ViewerClient.viewerActive()) return;
		boolean held = InputQuirks.REPLACE_CTRL_KEY_WITH_CMD_KEY
				? (ViewerClient.isInjectedKeyHeld(343) || ViewerClient.isInjectedKeyHeld(347))
				: (ViewerClient.isInjectedKeyHeld(341) || ViewerClient.isInjectedKeyHeld(345));
		if (held) cir.setReturnValue(true);
	}

	@Inject(method = "hasAltDown()Z", at = @At("RETURN"), cancellable = true)
	private void trio$viewerAlt(CallbackInfoReturnable<Boolean> cir) {
		if (ViewerClient.viewerActive() && (ViewerClient.isInjectedKeyHeld(342) || ViewerClient.isInjectedKeyHeld(346)))
			cir.setReturnValue(true);
	}
}
