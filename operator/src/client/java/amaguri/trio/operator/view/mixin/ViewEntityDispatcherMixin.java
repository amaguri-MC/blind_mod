package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import amaguri.trio.operator.view.OperatorView;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 操作役のときは視点主の実体だけを（視錐台無視で）描き、他（自分含む）は描かない。視点主は光最大。 */
@Mixin(EntityRenderDispatcher.class)
public abstract class ViewEntityDispatcherMixin {
	@Inject(method = "shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z",
			at = @At("HEAD"), cancellable = true)
	private void trioView$onlyViewer(Entity entity, Frustum frustum, double x, double y, double z,
			CallbackInfoReturnable<Boolean> cir) {
		if (!OperatorState.active()) return;
		cir.setReturnValue(OperatorView.isViewer(entity));
	}

	@Inject(method = "getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I", at = @At("HEAD"), cancellable = true)
	private void trioView$bright(Entity entity, float partial, CallbackInfoReturnable<Integer> cir) {
		if (OperatorState.active() && OperatorView.isViewer(entity)) cir.setReturnValue(OperatorView.FULL_BRIGHT);
	}
}
