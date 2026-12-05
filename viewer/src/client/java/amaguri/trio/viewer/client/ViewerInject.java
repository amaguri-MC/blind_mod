package amaguri.trio.viewer.client;

/** 注入中フラグ。他担当の Mixin は、これが true のとき自分の処理を素通しにしてよい（視点主が届いた入力を流している最中）。 */
public final class ViewerInject {
	private ViewerInject() {}

	public static volatile boolean injecting = false;
}
