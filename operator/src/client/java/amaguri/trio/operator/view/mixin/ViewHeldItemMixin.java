package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 暗い画面で showItems()==false のとき、手に持った物（両手）を描かない。この画面では視点主（演者）しか描かれないので全て対象。防具は別レイヤーなのでそのまま。 */
@Mixin(ItemInHandLayer.class)
public abstract class ViewHeldItemMixin {
	@Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;FF)V",
			at = @At("HEAD"), cancellable = true)
	private void trioView$hideHeld(PoseStack pose, SubmitNodeCollector collector, int light,
			ArmedEntityRenderState state, float a, float b, CallbackInfo ci) {
		if (OperatorState.active() && !OperatorState.showItems()) ci.cancel();
	}
}
