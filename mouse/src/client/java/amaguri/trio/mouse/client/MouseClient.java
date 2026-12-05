package amaguri.trio.mouse.client;

/** BlindClient から OperatorClient.init() の後に1回呼ぶ。役は OperatorState で毎回判定するので、ここで登録するものは今のところ無い。 */
public final class MouseClient {
	private MouseClient() {}

	public static void init() {}
}
