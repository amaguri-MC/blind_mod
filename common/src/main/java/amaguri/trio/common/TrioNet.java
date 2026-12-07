package amaguri.trio.common;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 通信の契約（司令塔所有。変更は司令塔に相談）。
 * 1つのMOD（blind_mod）を全員が入れ、役割は /blind コマンドの選択画面で選ぶ（サーバーが決める）。
 *
 * 流れ:
 *   /blind --> サーバー --OpenSelect--> 本人 --SelectRole--> サーバー
 *   視点主クライアント --ViewerState--> サーバー
 *   マウス係クライアント --MouseInput--> サーバー --MouseInput--> 視点主クライアント
 *   キーボード係クライアント --KeyInput--> サーバー --KeyInput--> 視点主クライアント
 *   サーバー --Status--> MODを入れた全員（変化時と20tickごと）
 *
 * サーバー側の中継は main（amaguri.trio.viewer.server.Relay）。LAN ならワールドを開いた人、専用サーバーならサーバーにも入れる。
 * MouseInput / KeyInput は同じ型を C2S と S2C の両方に登録する（中身をそのまま転送するため）。
 */
public final class TrioNet {
	private TrioNet() {}

	public static final String NS = "blind_mod";
	/** StatusPayload.mode: 3人分業モード（/blind）。 */
	public static final int MODE_TRIO = 0;
	/** StatusPayload.mode: 当てっこモード（/guess）。演者は全操作でき、観察者は真っ暗な空間で演者の動きだけを見る。 */
	public static final int MODE_GUESS = 1;
	/** 視点主をやめてから、また視点主を選べるまでの時間（秒）。 */
	public static final int VIEWER_COOLDOWN_SEC = 0; // 2026-12-07 ユーザー要望でクールダウン無し（戻すなら 600）

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String path) {
		return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(NS, path));
	}

	/**
	 * C2S 役割選択画面での操作。role は Role.id、-1 = 役割なし（全部外す）。サーバーが空き・クールダウン・上限を確かめて決める（だめなら断る）。
	 * add=false: その役「だけ」にする（持っている他の役は外す）。ふつうのクリック。
	 * add=true : テストプレイ用。その役を持っていなければ追加（1人 MAX_ROLES_PER_PLAYER まで）、持っていれば外す。Shift+クリック。
	 * 3人分業モードの VIEWER / MOUSE / KEYBOARD のみ。当てっこモード中は断る。
	 */
	public record SelectRolePayload(int role, boolean add) implements CustomPacketPayload {
		public static final Type<SelectRolePayload> TYPE = typeOf("select_role");
		public static final StreamCodec<RegistryFriendlyByteBuf, SelectRolePayload> CODEC = StreamCodec.of(
				(b, p) -> { b.writeVarInt(p.role); b.writeBoolean(p.add); },
				b -> new SelectRolePayload(b.readVarInt(), b.readBoolean()));
		@Override public Type<SelectRolePayload> type() { return TYPE; }
	}

	/** テストプレイ用: 1人が同時に持てる役の数。 */
	public static final int MAX_ROLES_PER_PLAYER = 2;

	/** S2C コマンド /blind を打った本人へ。役割選択画面を開かせる（中身は直後の StatusPayload を使う）。 */
	public record OpenSelectPayload() implements CustomPacketPayload {
		public static final Type<OpenSelectPayload> TYPE = typeOf("open_select");
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenSelectPayload> CODEC =
				StreamCodec.unit(new OpenSelectPayload());
		@Override public Type<OpenSelectPayload> type() { return TYPE; }
	}

	/** C2S 視点主から。画面（インベントリ・チャット等の Screen）を開いているか。変化したときに送る。 */
	public record ViewerStatePayload(boolean screenOpen) implements CustomPacketPayload {
		public static final Type<ViewerStatePayload> TYPE = typeOf("viewer_state");
		public static final StreamCodec<RegistryFriendlyByteBuf, ViewerStatePayload> CODEC = StreamCodec.of(
				(b, p) -> b.writeBoolean(p.screenOpen), b -> new ViewerStatePayload(b.readBoolean()));
		@Override public Type<ViewerStatePayload> type() { return TYPE; }
	}

	/**
	 * C2S（マウス係→サーバー）/ S2C（サーバー→視点主）。前回送ってからのマウス入力のまとめ。
	 * dx, dy: マウス係の生のマウス移動量（画面ピクセル単位、感度補正なし）。視点主側で自分の感度設定を通して使う。
	 * buttons[i], actions[i], mods[i]: ボタン番号(GLFW: 0=左 1=右 2=中)、1=押した 0=離した、GLFW修飾キー。起きた順。
	 * scrollX, scrollY: ホイール量の合計。
	 * 送る間隔はマウス係が最短 1/60 秒（何も起きていなければ送らない）。
	 */
	public record MouseInputPayload(float dx, float dy, int[] buttons, int[] actions, int[] mods,
			float scrollX, float scrollY) implements CustomPacketPayload {
		public static final Type<MouseInputPayload> TYPE = typeOf("mouse");
		public static final StreamCodec<RegistryFriendlyByteBuf, MouseInputPayload> CODEC = StreamCodec.of(
				(b, p) -> {
					b.writeFloat(p.dx); b.writeFloat(p.dy);
					b.writeVarIntArray(p.buttons); b.writeVarIntArray(p.actions); b.writeVarIntArray(p.mods);
					b.writeFloat(p.scrollX); b.writeFloat(p.scrollY);
				},
				b -> new MouseInputPayload(b.readFloat(), b.readFloat(), b.readVarIntArray(), b.readVarIntArray(),
						b.readVarIntArray(), b.readFloat(), b.readFloat()));
		@Override public Type<MouseInputPayload> type() { return TYPE; }
	}

	/**
	 * C2S（キーボード係→サーバー）/ S2C（サーバー→視点主）。前回送ってからのキー入力（起きた順）。
	 * keys[i]: GLFWキーコード、scancodes[i]: スキャンコード、actions[i]: GLFW の 1=押した 0=離した 2=リピート、mods[i]: GLFW修飾キー。
	 * chars: 文字入力（Unicodeコードポイント、チャット欄や看板の入力用）。
	 * 送る間隔はキーボード係が最短 1/60 秒（何も起きていなければ送らない）。
	 */
	public record KeyInputPayload(int[] keys, int[] scancodes, int[] actions, int[] mods, int[] chars)
			implements CustomPacketPayload {
		public static final Type<KeyInputPayload> TYPE = typeOf("key");
		public static final StreamCodec<RegistryFriendlyByteBuf, KeyInputPayload> CODEC = StreamCodec.of(
				(b, p) -> {
					b.writeVarIntArray(p.keys); b.writeVarIntArray(p.scancodes); b.writeVarIntArray(p.actions);
					b.writeVarIntArray(p.mods); b.writeVarIntArray(p.chars);
				},
				b -> new KeyInputPayload(b.readVarIntArray(), b.readVarIntArray(), b.readVarIntArray(),
						b.readVarIntArray(), b.readVarIntArray()));
		@Override public Type<KeyInputPayload> type() { return TYPE; }
	}

	/**
	 * S2C 3人の状況。サーバーが変化時と20tickごとに、MODを入れている全プレイヤー（ServerPlayNetworking.canSend で判定）へ送る。
	 * yourRoles: 受け手自身の役のビット集合（bit = 1 << Role.id、0 = なし）。テストプレイでは2つ持てる
	 *   （例: 視点主＋マウス係＝自分の画面を見ながら自分のマウスで操作し、キーボードだけ他人）。クライアントの「今の役」はこれだけで決まる。
	 * viewerEntityId: 視点主のプレイヤー実体ID（受け手と同じディメンションにいないとき・不在は -1）。
	 * *Name: 各役のプレイヤー名（不在は ""）。
	 * viewerScreenOpen: 視点主が Screen を開いているか（キーボード係の ESC の扱いに使う）。
	 * viewerCooldownSec: 受け手が視点主を選べるようになるまでの残り秒（0 = 選べる）。
	 *   視点主をやめた（他の役・役なし・切断）時刻から10分間は、その人は視点主を選べない（景色の使い回し防止）。
	 *   マウス係⇔キーボード係の交代にクールダウンは無い。
	 * mode: MODE_TRIO / MODE_GUESS。当てっこモード中は viewer* が演者を指し、mouseName/keyboardName は ""。
	 * showItems: 当てっこモードで観察者に演者の持ち物（手に持った物）を見せるか。3人分業モードでは常に true。
	 * recording: 当てっこモードで演者の動きを録画中か。replayTicks: 今ある録画の長さ（tick、無ければ 0）。
	 */
	public record StatusPayload(int yourRoles, int viewerEntityId, String viewerName, String mouseName,
			String keyboardName, boolean viewerScreenOpen, int viewerCooldownSec, int mode, boolean showItems,
			boolean recording, int replayTicks) implements CustomPacketPayload {
		public static final Type<StatusPayload> TYPE = typeOf("status");
		public static final StreamCodec<RegistryFriendlyByteBuf, StatusPayload> CODEC = StreamCodec.of(
				(b, p) -> {
					b.writeVarInt(p.yourRoles); b.writeVarInt(p.viewerEntityId); b.writeUtf(p.viewerName); b.writeUtf(p.mouseName);
					b.writeUtf(p.keyboardName); b.writeBoolean(p.viewerScreenOpen);
					b.writeVarInt(p.viewerCooldownSec); b.writeVarInt(p.mode); b.writeBoolean(p.showItems);
					b.writeBoolean(p.recording); b.writeVarInt(p.replayTicks);
				},
				b -> new StatusPayload(b.readVarInt(), b.readVarInt(), b.readUtf(), b.readUtf(), b.readUtf(), b.readBoolean(),
						b.readVarInt(), b.readVarInt(), b.readBoolean(),
						b.readBoolean(), b.readVarInt()));
		@Override public Type<StatusPayload> type() { return TYPE; }
		/** 受け手がその役を持っているか。 */
		public boolean has(Role r) { return r != null && (yourRoles & (1 << r.id)) != 0; }
		/** 受け手の役（Role の宣言順）。 */
		public java.util.List<Role> roles() {
			java.util.List<Role> l = new java.util.ArrayList<>();
			for (Role r : Role.values()) if (has(r)) l.add(r);
			return l;
		}
		/** 代表の役（VIEWER > MOUSE > KEYBOARD > WATCHER の先頭。なしは null）。役の判定には has() を使うこと。 */
		public Role role() { var l = roles(); return l.isEmpty() ? null : l.get(0); }
		/** 表示用「マウス係＋キーボード係」。なしは "-"。 */
		public String rolesLabel() {
			var l = roles();
			if (l.isEmpty()) return "-";
			StringBuilder sb = new StringBuilder();
			for (Role r : l) { if (sb.length() > 0) sb.append("＋"); sb.append(r.jaName); }
			return sb.toString();
		}
		public boolean mouseOnline() { return !mouseName.isEmpty(); }
		public boolean keyboardOnline() { return !keyboardName.isEmpty(); }
	}

	/** 録画の最大の長さ（tick）。超えたら自動で録画を止める。 */
	public static final int REPLAY_MAX_TICKS = 20 * 120;

	/** 録画の1tick分。座標は録画開始時の演者の位置からの相対（ブロック）。 */
	public record Frame(float dx, float dy, float dz, float yRot, float xRot, float yBodyRot, float yHeadRot,
			int pose, int flags) {
		/** flags のビット。 */
		public static final int SWING_MAIN = 1, SWING_OFF = 2, SNEAK = 4, SPRINT = 8, USING_MAIN = 16,
				USING_OFF = 32, ON_GROUND = 64;
		public static final StreamCodec<RegistryFriendlyByteBuf, Frame> CODEC = StreamCodec.of(
				(b, f) -> {
					b.writeFloat(f.dx); b.writeFloat(f.dy); b.writeFloat(f.dz); b.writeFloat(f.yRot); b.writeFloat(f.xRot);
					b.writeFloat(f.yBodyRot); b.writeFloat(f.yHeadRot); b.writeVarInt(f.pose); b.writeVarInt(f.flags);
				},
				b -> new Frame(b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(),
						b.readFloat(), b.readFloat(), b.readVarInt(), b.readVarInt()));
		public boolean has(int bit) { return (flags & bit) != 0; }
	}

	/**
	 * 装備の変化。tick 番目のフレームから slot の見た目が stack になる（tick 0 には全スロットの初期状態が必ず入る）。
	 * slot: EquipmentSlot の ordinal（MAINHAND, OFFHAND, FEET, LEGS, CHEST, HEAD を使う）。
	 */
	public record EquipChange(int tick, int slot, net.minecraft.world.item.ItemStack stack) {
		public static final StreamCodec<RegistryFriendlyByteBuf, EquipChange> CODEC = StreamCodec.of(
				(b, c) -> { b.writeVarInt(c.tick); b.writeVarInt(c.slot);
					net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.encode(b, c.stack); },
				b -> new EquipChange(b.readVarInt(), b.readVarInt(),
						net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.decode(b)));
	}

	/**
	 * S2C 録画データ。/guess rec stop（または最大長で自動停止）のとき、サーバーが観察者全員へ送る（途中参加の観察者にも参加時に送る）。
	 * actorUuid: 演者（見た目のスキンに使う）。frames: 1tick ごと。equips: 装備の変化。大きいので registerLarge。
	 */
	public record GuessReplayPayload(java.util.UUID actorUuid, String actorName, java.util.List<Frame> frames,
			java.util.List<EquipChange> equips) implements CustomPacketPayload {
		public static final Type<GuessReplayPayload> TYPE = typeOf("guess_replay");
		public static final StreamCodec<RegistryFriendlyByteBuf, GuessReplayPayload> CODEC = StreamCodec.of(
				(b, p) -> {
					b.writeUUID(p.actorUuid); b.writeUtf(p.actorName);
					b.writeVarInt(p.frames.size()); for (Frame f : p.frames) Frame.CODEC.encode(b, f);
					b.writeVarInt(p.equips.size()); for (EquipChange c : p.equips) EquipChange.CODEC.encode(b, c);
				},
				b -> {
					java.util.UUID u = b.readUUID(); String n = b.readUtf();
					int nf = b.readVarInt(); java.util.List<Frame> fs = new java.util.ArrayList<>(nf);
					for (int i = 0; i < nf; i++) fs.add(Frame.CODEC.decode(b));
					int ne = b.readVarInt(); java.util.List<EquipChange> es = new java.util.ArrayList<>(ne);
					for (int i = 0; i < ne; i++) es.add(EquipChange.CODEC.decode(b));
					return new GuessReplayPayload(u, n, fs, es);
				});
		@Override public Type<GuessReplayPayload> type() { return TYPE; }
	}

	/** S2C /guess replay（演者が打つ）で観察者全員へ。受けた観察者は手元の録画を最初から再生する。 */
	public record GuessPlayPayload() implements CustomPacketPayload {
		public static final Type<GuessPlayPayload> TYPE = typeOf("guess_play");
		public static final StreamCodec<RegistryFriendlyByteBuf, GuessPlayPayload> CODEC =
				StreamCodec.unit(new GuessPlayPayload());
		@Override public Type<GuessPlayPayload> type() { return TYPE; }
	}

	/** main 入口（BlindMod）で1回呼ぶ。 */
	public static void registerTypes() {
		PayloadTypeRegistry.serverboundPlay().register(SelectRolePayload.TYPE, SelectRolePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OpenSelectPayload.TYPE, OpenSelectPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ViewerStatePayload.TYPE, ViewerStatePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(MouseInputPayload.TYPE, MouseInputPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(KeyInputPayload.TYPE, KeyInputPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(MouseInputPayload.TYPE, MouseInputPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(KeyInputPayload.TYPE, KeyInputPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(StatusPayload.TYPE, StatusPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().registerLarge(GuessReplayPayload.TYPE, GuessReplayPayload.CODEC, 4 * 1024 * 1024);
		PayloadTypeRegistry.clientboundPlay().register(GuessPlayPayload.TYPE, GuessPlayPayload.CODEC);
	}
}
