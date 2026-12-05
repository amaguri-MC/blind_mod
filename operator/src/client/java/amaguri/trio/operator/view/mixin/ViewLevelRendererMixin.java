package amaguri.trio.operator.view.mixin;

import amaguri.trio.operator.OperatorState;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 操作役のときは背景のクリア色（render の fogColor 引数）を黒にする。 */
@Mixin(LevelRenderer.class)
public abstract class ViewLevelRendererMixin {
	@Inject(method = "render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V",
			at = @At("HEAD"))
	private void trioView$blackClear(GraphicsResourceAllocator alloc, DeltaTracker dt, boolean b1,
			CameraRenderState cam, Matrix4fc m, GpuBufferSlice fog, Vector4f clear, boolean b2, CallbackInfo ci) {
		if (OperatorState.active()) clear.set(0f, 0f, 0f, 1f);
	}
}
