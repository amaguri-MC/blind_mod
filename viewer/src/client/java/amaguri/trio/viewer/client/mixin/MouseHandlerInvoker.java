package amaguri.trio.viewer.client.mixin;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** MouseHandler の private な入口を呼ぶためのアクセサ。 */
@Mixin(MouseHandler.class)
public interface MouseHandlerInvoker {
	@Invoker("onButton")
	void trio$onButton(long window, MouseButtonInfo info, int action);

	@Invoker("onScroll")
	void trio$onScroll(long window, double xoffset, double yoffset);

	@Invoker("onMove")
	void trio$onMove(long window, double x, double y);
}
