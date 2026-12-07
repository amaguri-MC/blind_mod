package amaguri.trio.operator.input.mixin;

import amaguri.trio.operator.input.InputCapture;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 毎フレームの末尾で入力をまとめて送る。 */
@Mixin(Minecraft.class)
public abstract class InputMinecraftMixin {
	@Inject(method = "runTick(Z)V", at = @At("TAIL"))
	private void trio$frame(boolean advance, CallbackInfo ci) {
		InputCapture.frame();
		amaguri.trio.operator.input.LocalBlock.openPendingChat();
	}
}
