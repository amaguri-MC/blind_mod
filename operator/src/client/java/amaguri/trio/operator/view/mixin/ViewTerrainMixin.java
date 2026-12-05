package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import com.mojang.blaze3d.textures.GpuSampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 操作役のときは地形（チャンクのメッシュ）を一切描かない。 */
@Mixin(ChunkSectionsToRender.class)
public abstract class ViewTerrainMixin {
	@Inject(method = "renderGroup(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayerGroup;Lcom/mojang/blaze3d/textures/GpuSampler;)V",
			at = @At("HEAD"), cancellable = true)
	private void trioView$noTerrain(ChunkSectionLayerGroup group, GpuSampler sampler, CallbackInfo ci) {
		if (OperatorState.active()) ci.cancel();
	}
}
