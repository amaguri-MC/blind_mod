package amaguri.trio.viewer.server;

import amaguri.trio.common.Role;
import amaguri.trio.common.TrioNet;
import amaguri.trio.common.TrioNet.EquipChange;
import amaguri.trio.common.TrioNet.Frame;
import amaguri.trio.common.TrioNet.GuessPlayPayload;
import amaguri.trio.common.TrioNet.GuessReplayPayload;
import amaguri.trio.common.TrioNet.KeyInputPayload;
import amaguri.trio.common.TrioNet.MouseInputPayload;
import amaguri.trio.common.TrioNet.OpenSelectPayload;
import amaguri.trio.common.TrioNet.SelectRolePayload;
import amaguri.trio.common.TrioNet.StatusPayload;
import amaguri.trio.common.TrioNet.ViewerStatePayload;
import java.util.EnumMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** サーバー側の中継: 役割の管理、/blind、操作役の観戦と setCamera、入力の転送、Status の配信。 */
public final class Relay {
	private Relay() {}

	private static final int MAX_PER_SECOND = 120;
	private static final long SECOND_NANOS = 1_000_000_000L;

	private static final Map<Role, UUID> holders = new EnumMap<>(Role.class);
	/** 操作役になる前のゲームモード（操作役でなくなるときに戻す）。 */
	private static final Map<UUID, GameType> savedModes = new HashMap<>();
	/** 視点主をやめた時刻（System.nanoTime）。 */
	private static final Map<UUID, Long> viewerQuit = new HashMap<>();
	private static final Map<UUID, long[]> buckets = new HashMap<>();
	private static boolean viewerScreenOpen = false;
	/** 当てっこモード（/guess）。演者は holders の VIEWER、観察者は watchers。 */
	private static boolean guessMode = false;
	private static boolean showItems = true;
	private static final Set<UUID> watchers = new HashSet<>();

	// 録画（当てっこモードの演者の動き）
	private static final EquipmentSlot[] REC_SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
			EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
	private static boolean recording = false;
	private static List<Frame> recFrames = new ArrayList<>();
	private static List<EquipChange> recEquips = new ArrayList<>();
	private static final ItemStack[] recLastEquip = new ItemStack[REC_SLOTS.length];
	private static double recOx, recOy, recOz;
	private static ServerLevel recLevel;
	private static boolean recLastSwinging = false;
	private static int recLastSwingTime = 0;
	/** 最後の1本。途中参加の観察者にも送る。 */
	private static GuessReplayPayload lastReplay = null;

	private static boolean mayControlReplay(net.minecraft.commands.CommandSourceStack src) {
		if (!guessMode) {
			src.sendFailure(Component.literal("当てっこモード中ではありません（/guess start <プレイヤー> で開始）"));
			return false;
		}
		ServerPlayer p = src.getPlayer();
		boolean actor = p != null && p.getUUID().equals(holders.get(Role.VIEWER));
		if (!actor && !src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
			src.sendFailure(Component.literal("録画・再生は演者本人か権限レベル2以上だけが使えます"));
			return false;
		}
		return true;
	}

	private static int recCommand(net.minecraft.commands.CommandSourceStack src, boolean start) {
		if (!mayControlReplay(src)) return 0;
		MinecraftServer server = src.getServer();
		if (start) {
			ServerPlayer actor = onlineViewer(server);
			if (actor == null) {
				src.sendFailure(Component.literal("演者がオンラインではありません"));
				return 0;
			}
			startRecording(server, actor);
			src.sendSuccess(() -> Component.literal("録画を始めました（最大 " + (TrioNet.REPLAY_MAX_TICKS / 20) + " 秒）"), false);
		} else {
			if (!recording) {
				src.sendFailure(Component.literal("録画していません"));
				return 0;
			}
			stopRecording(server);
			src.sendSuccess(() -> Component.literal("録画を止めて観察者へ送りました"), false);
		}
		return 1;
	}

	private static int replayCommand(net.minecraft.commands.CommandSourceStack src) {
		if (!mayControlReplay(src)) return 0;
		if (lastReplay == null) {
			src.sendFailure(Component.literal("再生できる録画がありません（/guess rec start で録画）"));
			return 0;
		}
		for (UUID id : watchers) {
			ServerPlayer w = src.getServer().getPlayerList().getPlayer(id);
			if (w != null && ServerPlayNetworking.canSend(w, GuessPlayPayload.TYPE))
				ServerPlayNetworking.send(w, new GuessPlayPayload());
		}
		return 1;
	}

	private static final String GUESS_MSG = "当てっこモード中です。/guess stop で終了";

	public static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				dispatcher.register(Commands.literal("guess")
						.then(Commands.literal("start").then(Commands.argument("player", EntityArgument.player())
								.executes(ctx -> {
									ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
									MinecraftServer server = ctx.getSource().getServer();
									if (!ServerPlayNetworking.canSend(target, StatusPayload.TYPE)) {
										ctx.getSource().sendFailure(Component.literal("その人は Blind Mod が入っていないため演者にできません"));
										return 0;
									}
									startGuess(server, target);
									return 1;
								})))
						.then(Commands.literal("items")
								.then(Commands.literal("on").executes(ctx -> {
									showItems = true;
									broadcastStatus(ctx.getSource().getServer());
									return 1;
								}))
								.then(Commands.literal("off").executes(ctx -> {
									showItems = false;
									broadcastStatus(ctx.getSource().getServer());
									return 1;
								})))
						.then(Commands.literal("stop").executes(ctx -> {
							stopGuess(ctx.getSource().getServer());
							return 1;
						}))
						.then(Commands.literal("rec")
								.then(Commands.literal("start").executes(ctx -> recCommand(ctx.getSource(), true)))
								.then(Commands.literal("stop").executes(ctx -> recCommand(ctx.getSource(), false))))
						.then(Commands.literal("replay").executes(ctx -> replayCommand(ctx.getSource())))));

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				dispatcher.register(Commands.literal("blind").executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayer();
					if (p == null) {
						ctx.getSource().sendFailure(Component.literal("このコマンドはプレイヤーだけが使えます"));
						return 0;
					}
					if (guessMode) {
						p.sendSystemMessage(Component.literal(GUESS_MSG));
						return 0;
					}
					if (!ServerPlayNetworking.canSend(p, OpenSelectPayload.TYPE)) {
						ctx.getSource().sendFailure(Component.literal("Blind Mod が入っていないため、役割選択画面を開けません"));
						return 0;
					}
					ServerPlayNetworking.send(p, new OpenSelectPayload());
					sendStatus(p.level().getServer(), p);
					return 1;
				})));

		ServerPlayNetworking.registerGlobalReceiver(SelectRolePayload.TYPE, (payload, ctx) -> {
			ServerPlayer p = ctx.player();
			MinecraftServer server = ctx.server();
			server.execute(() -> onSelect(server, p, payload.role(), payload.add()));
		});

		ServerPlayNetworking.registerGlobalReceiver(ViewerStatePayload.TYPE, (payload, ctx) -> {
			ServerPlayer p = ctx.player();
			MinecraftServer server = ctx.server();
			server.execute(() -> {
				if (!p.getUUID().equals(holders.get(Role.VIEWER))) return;
				if (viewerScreenOpen != payload.screenOpen()) {
					viewerScreenOpen = payload.screenOpen();
					broadcastStatus(server);
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(MouseInputPayload.TYPE, (payload, ctx) -> {
			ServerPlayer p = ctx.player();
			MinecraftServer server = ctx.server();
			server.execute(() -> {
				if (!p.getUUID().equals(holders.get(Role.MOUSE))) return;
				if (p.getUUID().equals(holders.get(Role.VIEWER))) return; // 視点主本人の分は転送しない
				if (!allow(p.getUUID())) return;
				forwardToViewer(server, payload, MouseInputPayload.TYPE);
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(KeyInputPayload.TYPE, (payload, ctx) -> {
			ServerPlayer p = ctx.player();
			MinecraftServer server = ctx.server();
			server.execute(() -> {
				if (!p.getUUID().equals(holders.get(Role.KEYBOARD))) return;
				if (p.getUUID().equals(holders.get(Role.VIEWER))) return; // 視点主本人の分は転送しない
				if (!allow(p.getUUID())) return;
				forwardToViewer(server, payload, KeyInputPayload.TYPE);
			});
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ServerPlayer p = handler.getPlayer();
			UUID id = p.getUUID();
			if (guessMode && id.equals(holders.get(Role.VIEWER))) {
				stopGuess(server);
				return;
			}
			Set<Role> hadRoles = rolesOf(id);
			boolean had = !hadRoles.isEmpty();
			watchers.remove(id);
			if (hadRoles.contains(Role.VIEWER)) viewerQuit.put(id, System.nanoTime());
			holders.values().removeIf(id::equals);
			if (!id.equals(holders.get(Role.VIEWER))) {
				// 視点主が抜けたら画面状態は消す
				if (!holders.containsKey(Role.VIEWER)) viewerScreenOpen = false;
			}
			restoreMode(p);
			buckets.remove(id);
			if (had) broadcastStatus(server);
		});

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer p = handler.getPlayer();
			if (guessMode && !p.getUUID().equals(holders.get(Role.VIEWER))
					&& ServerPlayNetworking.canSend(p, StatusPayload.TYPE)) {
				addWatcher(p);
				if (lastReplay != null && !recording && ServerPlayNetworking.canSend(p, GuessReplayPayload.TYPE))
					ServerPlayNetworking.send(p, lastReplay);
				syncOperators(server);
				broadcastStatus(server);
			} else {
				sendStatus(server, p);
			}
		});

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			recordTick(server);
			if (server.getTickCount() % 20 != 0) return;
			syncOperators(server);
			broadcastStatus(server);
		});

		ServerLifecycleEvents.SERVER_STOPPING.register(server -> { clearAllRoles(server); clearAll(); });
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clearAll());
	}

	private static void clearAll() {
		holders.clear();
		savedModes.clear();
		buckets.clear();
		viewerQuit.clear();
		viewerScreenOpen = false;
		guessMode = false;
		showItems = true;
		watchers.clear();
		discardRecording();
	}

	// ---- 役割 ----

	/** そのプレイヤーが持つ役（Role の宣言順）。 */
	private static Set<Role> rolesOf(UUID id) {
		Set<Role> r = java.util.EnumSet.noneOf(Role.class);
		if (watchers.contains(id)) r.add(Role.WATCHER);
		for (Map.Entry<Role, UUID> e : holders.entrySet()) if (e.getValue().equals(id)) r.add(e.getKey());
		return r;
	}

	private static String label(Set<Role> roles) {
		StringBuilder sb = new StringBuilder();
		for (Role r : roles) { if (sb.length() > 0) sb.append("＋"); sb.append(r.jaName); }
		return sb.toString();
	}

	private static int cooldownSec(UUID id) {
		Long t = viewerQuit.get(id);
		if (t == null) return 0;
		long remain = TrioNet.VIEWER_COOLDOWN_SEC - (System.nanoTime() - t) / SECOND_NANOS;
		if (remain <= 0) { viewerQuit.remove(id); return 0; }
		return (int) remain;
	}

	/** ロールの追加・変更。add=false: その役だけにする。add=true: 持っていれば外し、無ければ追加（最大 MAX_ROLES_PER_PLAYER）。role=-1: 全部外す。 */
	private static void onSelect(MinecraftServer server, ServerPlayer p, int roleId, boolean add) {
		if (guessMode) {
			p.sendSystemMessage(Component.literal(GUESS_MSG));
			return;
		}
		Role want = null;
		if (roleId != -1) {
			want = Role.byId(roleId);
			if (want == null || want == Role.WATCHER) return;
		}
		UUID id = p.getUUID();
		Set<Role> cur = rolesOf(id);
		Set<Role> next = java.util.EnumSet.noneOf(Role.class);
		if (want != null) {
			if (!add) {
				next.add(want);
			} else {
				next.addAll(cur);
				if (cur.contains(want)) {
					next.remove(want);
				} else {
					if (cur.size() >= TrioNet.MAX_ROLES_PER_PLAYER) {
						p.sendSystemMessage(Component.literal("役は同時に " + TrioNet.MAX_ROLES_PER_PLAYER
								+ " つまでです。先にどれかを外してください"));
						return;
					}
					next.add(want);
				}
			}
		}
		if (next.equals(cur)) return; // 選び直しは何もしない

		// 新しく持つ役の確認（クールダウン・埋まり）。1つでも断られたら何も変えない
		for (Role r : next) {
			if (cur.contains(r)) continue;
			if (r == Role.VIEWER) {
				int cd = cooldownSec(id);
				if (cd > 0) {
					p.sendSystemMessage(Component.literal("視点主はあと " + (cd / 60) + "分" + (cd % 60) + "秒 選べません"));
					return;
				}
			}
			UUID holder = holders.get(r);
			if (holder != null && !holder.equals(id)) {
				ServerPlayer other = server.getPlayerList().getPlayer(holder);
				if (other != null) {
					p.sendSystemMessage(Component.literal(r.jaName + "は既に " + other.getPlainTextName()
							+ " さんが担当しています。別の役を選ぶか、相手が役を外れるのを待ってください"));
					return;
				}
				holders.remove(r); // オフラインの古い登録
			}
		}

		for (Role r : cur) {
			if (next.contains(r)) continue;
			holders.remove(r);
			if (r == Role.VIEWER) {
				viewerScreenOpen = false;
				viewerQuit.put(id, System.nanoTime());
			}
		}
		for (Role r : next) holders.put(r, id);

		refreshMode(p);

		if (next.isEmpty()) {
			p.sendSystemMessage(Component.literal("役割を外しました"));
		} else {
			p.sendSystemMessage(Component.literal("役割: " + label(next)));
		}
		syncOperators(server);
		broadcastStatus(server);
	}

	/** 操作役を持ち、かつ視点主を持たない人だけ観戦モードにする。それ以外は元のゲームモードへ戻す。 */
	private static void refreshMode(ServerPlayer p) {
		UUID id = p.getUUID();
		boolean spectate = id.equals(holders.get(Role.MOUSE)) || id.equals(holders.get(Role.KEYBOARD));
		if (id.equals(holders.get(Role.VIEWER))) spectate = false;
		if (spectate) {
			savedModes.putIfAbsent(id, p.gameMode.getGameModeForPlayer());
			if (!p.isSpectator()) p.setGameMode(GameType.SPECTATOR);
		} else {
			restoreMode(p);
		}
	}

	/** 操作役でなくなる人: カメラを自分へ戻し、覚えたゲームモード（無ければ SURVIVAL）へ戻す。 */
	private static void restoreMode(ServerPlayer p) {
		GameType saved = savedModes.remove(p.getUUID());
		if (saved == null) return; // 操作役ではなかった
		p.setCamera(p);
		p.setGameMode(saved);
	}

	// ---- 当てっこモード ----

	private static void addWatcher(ServerPlayer p) {
		UUID id = p.getUUID();
		watchers.add(id);
		savedModes.putIfAbsent(id, p.gameMode.getGameModeForPlayer());
		if (!p.isSpectator()) p.setGameMode(GameType.SPECTATOR);
	}

	/** 全員の役を外し、ゲームモードとカメラを戻す。 */
	private static void clearAllRoles(MinecraftServer server) {
		Set<UUID> all = new HashSet<>(holders.values());
		all.addAll(watchers);
		all.addAll(savedModes.keySet());
		holders.clear();
		watchers.clear();
		for (UUID id : all) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null) restoreMode(p);
		}
		savedModes.clear();
		viewerScreenOpen = false;
	}

	private static void discardRecording() {
		recording = false;
		recFrames = new ArrayList<>();
		recEquips = new ArrayList<>();
		recLevel = null;
		lastReplay = null;
	}

	private static void startRecording(MinecraftServer server, ServerPlayer actor) {
		discardRecording();
		recording = true;
		recLevel = actor.level();
		recOx = actor.getX();
		recOy = actor.getY();
		recOz = actor.getZ();
		recLastSwinging = false;
		recLastSwingTime = 0;
		for (int i = 0; i < recLastEquip.length; i++) recLastEquip[i] = null;
		broadcastStatus(server);
	}

	/** 録画を止めて、観察者全員へ送る。 */
	private static void stopRecording(MinecraftServer server) {
		if (!recording) return;
		recording = false;
		ServerPlayer actor = onlineViewer(server);
		UUID uuid = holders.get(Role.VIEWER);
		if (recFrames.isEmpty() || uuid == null) {
			lastReplay = null;
		} else {
			lastReplay = new GuessReplayPayload(uuid, actor == null ? "" : actor.getPlainTextName(),
					new ArrayList<>(recFrames), new ArrayList<>(recEquips));
			for (UUID id : watchers) {
				ServerPlayer w = server.getPlayerList().getPlayer(id);
				if (w != null && ServerPlayNetworking.canSend(w, GuessReplayPayload.TYPE))
					ServerPlayNetworking.send(w, lastReplay);
			}
		}
		recFrames = new ArrayList<>();
		recEquips = new ArrayList<>();
		recLevel = null;
		broadcastStatus(server);
	}

	private static void recordTick(MinecraftServer server) {
		if (!recording) return;
		ServerPlayer a = onlineViewer(server);
		if (!guessMode || a == null || a.level() != recLevel) {
			stopRecording(server); // 演者が別ディメンションへ移った・いなくなった
			return;
		}
		int tick = recFrames.size();
		for (int i = 0; i < REC_SLOTS.length; i++) {
			ItemStack cur = a.getItemBySlot(REC_SLOTS[i]);
			if (recLastEquip[i] == null || !ItemStack.matches(recLastEquip[i], cur)) {
				ItemStack copy = cur.copy();
				recLastEquip[i] = copy;
				recEquips.add(new EquipChange(tick, REC_SLOTS[i].ordinal(), copy.copy()));
			}
		}
		int flags = 0;
		boolean swung = a.swinging && (a.swingTime == 0 || !recLastSwinging || a.swingTime < recLastSwingTime);
		if (swung) flags |= a.swingingArm == InteractionHand.OFF_HAND ? Frame.SWING_OFF : Frame.SWING_MAIN;
		recLastSwinging = a.swinging;
		recLastSwingTime = a.swingTime;
		if (a.isShiftKeyDown()) flags |= Frame.SNEAK;
		if (a.isSprinting()) flags |= Frame.SPRINT;
		if (a.isUsingItem()) flags |= a.getUsedItemHand() == InteractionHand.OFF_HAND ? Frame.USING_OFF : Frame.USING_MAIN;
		if (a.onGround()) flags |= Frame.ON_GROUND;
		recFrames.add(new Frame((float) (a.getX() - recOx), (float) (a.getY() - recOy), (float) (a.getZ() - recOz),
				a.getYRot(), a.getXRot(), a.yBodyRot, a.yHeadRot, a.getPose().ordinal(), flags));
		if (recFrames.size() >= TrioNet.REPLAY_MAX_TICKS) stopRecording(server);
	}

	private static void startGuess(MinecraftServer server, ServerPlayer performer) {
		clearAllRoles(server);
		discardRecording();
		guessMode = true;
		holders.put(Role.VIEWER, performer.getUUID());
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p == performer || !ServerPlayNetworking.canSend(p, StatusPayload.TYPE)) continue;
			addWatcher(p);
		}
		syncOperators(server);
		broadcastStatus(server);
	}

	private static void stopGuess(MinecraftServer server) {
		clearAllRoles(server);
		discardRecording();
		guessMode = false;
		showItems = true;
		broadcastStatus(server);
	}

	// ---- 観戦・setCamera ----

	private static ServerPlayer onlineViewer(MinecraftServer server) {
		UUID v = holders.get(Role.VIEWER);
		return v == null ? null : server.getPlayerList().getPlayer(v);
	}

	private static void syncOperators(MinecraftServer server) {
		ServerPlayer viewer = onlineViewer(server);
		List<UUID> ops = new ArrayList<>();
		if (guessMode) {
			ops.addAll(watchers);
		} else {
			UUID vid = holders.get(Role.VIEWER);
			for (Role r : new Role[] {Role.MOUSE, Role.KEYBOARD}) {
				UUID u = holders.get(r);
				if (u != null && !u.equals(vid) && !ops.contains(u)) ops.add(u);
			}
		}
		for (UUID id : ops) {
			ServerPlayer op = server.getPlayerList().getPlayer(id);
			if (op == null) continue;
			if (!op.isSpectator()) {
				savedModes.putIfAbsent(id, op.gameMode.getGameModeForPlayer());
				op.setGameMode(GameType.SPECTATOR);
			}
			if (viewer == null || viewer == op || !viewer.isAlive() || viewer.isRemoved()) {
				if (op.getCamera() != op) op.setCamera(op);
				continue;
			}
			if (viewer.level() != op.level()) {
				op.teleportTo(viewer.level(), viewer.getX(), viewer.getY(), viewer.getZ(), Set.of(),
						viewer.getYRot(), viewer.getXRot(), false);
			}
			if (op.getCamera() != viewer) op.setCamera(viewer);
		}
	}

	// ---- 転送 ----

	private static boolean allow(UUID id) {
		long now = System.nanoTime();
		long[] b = buckets.computeIfAbsent(id, k -> new long[] {now, 0});
		if (now - b[0] >= SECOND_NANOS) { b[0] = now; b[1] = 0; }
		if (b[1] >= MAX_PER_SECOND) return false;
		b[1]++;
		return true;
	}

	private static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> void forwardToViewer(
			MinecraftServer server, T payload,
			net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<T> type) {
		ServerPlayer viewer = onlineViewer(server);
		if (viewer == null) return;
		if (!ServerPlayNetworking.canSend(viewer, type)) return;
		ServerPlayNetworking.send(viewer, payload);
	}

	// ---- Status ----

	private static String nameOf(MinecraftServer server, Role r) {
		UUID id = holders.get(r);
		if (id == null) return "";
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		return p == null ? "" : p.getPlainTextName();
	}

	private static void sendStatus(MinecraftServer server, ServerPlayer to) {
		if (!ServerPlayNetworking.canSend(to, StatusPayload.TYPE)) return;
		int mask = 0;
		for (Role r : rolesOf(to.getUUID())) mask |= 1 << r.id;
		ServerPlayer viewer = onlineViewer(server);
		int viewerId = (viewer != null && viewer.level() == to.level()) ? viewer.getId() : -1;
		boolean screen = viewer != null && viewerScreenOpen;
		ServerPlayNetworking.send(to, new StatusPayload(mask, viewerId,
				nameOf(server, Role.VIEWER), nameOf(server, Role.MOUSE), nameOf(server, Role.KEYBOARD), screen, cooldownSec(to.getUUID()),
				guessMode ? TrioNet.MODE_GUESS : TrioNet.MODE_TRIO, !guessMode || showItems,
				guessMode && recording,
				!guessMode ? 0 : recording ? recFrames.size() : (lastReplay == null ? 0 : lastReplay.frames().size())));
	}

	private static void broadcastStatus(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) sendStatus(server, p);
	}
}
