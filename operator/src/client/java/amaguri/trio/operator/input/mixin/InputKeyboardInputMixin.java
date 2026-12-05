package amaguri.trio.operator.input.mixin;

import amaguri.trio.operator.input.LocalBlock;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 操作役は自分のキャラの移動入力をゼロにする。 */
@Mixin(value = KeyboardInput.class, priority = 2000)
public abstract class InputKeyboardInputMixin extends ClientInput {
	@Inject(method = "tick()V", at = @At("TAIL"))
	private void trio$zeroMove(CallbackInfo ci) {
		if (!LocalBlock.blocking()) return;
		this.keyPresses = Input.EMPTY;
		this.moveVector = Vec2.ZERO;
	}
}
