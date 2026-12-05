package amaguri.trio.operator.replay;

import amaguri.trio.common.TrioNet.Frame;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;

/**
 * リプレイ用の偽プレイヤー（クライアントだけに存在）。バニラの tick / aiStep / 姿勢更新は全て止め、
 * ReplayClient が毎tick apply() で Frame の内容をそのまま反映する。
 */
public final class ReplayPlayer extends RemotePlayer {
	/** スキンを借りる演者の UUID（偽プレイヤー自身の UUID は ClientLevel の重複を避けるため別物）。 */
	private final UUID skinUuid;

	public ReplayPlayer(ClientLevel level, GameProfile profile, UUID skinUuid) {
		super(level, profile);
		this.skinUuid = skinUuid;
		setNoGravity(true);
		this.noPhysics = true;
		setInvulnerable(true);
		setSilent(true);
	}

	// ---- バニラの自律動作を止める ----
	@Override public void tick() {}
	@Override public void aiStep() {}
	@Override protected void updatePlayerPose() {}
	@Override public boolean shouldRenderAtSqrDistance(double d) { return true; }

	@Override public PlayerSkin getSkin() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() != null) {
			PlayerInfo info = mc.getConnection().getPlayerInfo(skinUuid);
			if (info != null) return info.getSkin();
		}
		return super.getSkin();
	}

	/** 現在位置・向きを「前tick値」にもそろえる（補間で飛ばないように）。 */
	public void snapOld() {
		setOldPosAndRot();
		yBodyRotO = yBodyRot;
		yHeadRotO = yHeadRot;
	}

	/** 1tick分のフレームを反映する。base は基準点。first のときは補間なし（前tick値も同じにする）。 */
	public void apply(Frame f, Vec3 base, boolean first) {
		// 前tick値を今の値で更新してから新しい値を入れる → 描画側が補間する
		setOldPosAndRot();
		yBodyRotO = yBodyRot;
		yHeadRotO = yHeadRot;
		Vec3 old = position();

		double nx = base.x + f.dx(), ny = base.y + f.dy(), nz = base.z + f.dz();
		setPos(nx, ny, nz);
		setYRot(f.yRot());
		setXRot(f.xRot());
		yBodyRot = f.yBodyRot();
		setYHeadRot(f.yHeadRot());
		if (first) snapOld();

		Pose[] poses = Pose.values();
		if (f.pose() >= 0 && f.pose() < poses.length) setPose(poses[f.pose()]);
		setShiftKeyDown(f.has(Frame.SNEAK));
		setSprinting(f.has(Frame.SPRINT));
		setOnGround(f.has(Frame.ON_GROUND));

		// 腕振り
		if (f.has(Frame.SWING_MAIN)) swing(InteractionHand.MAIN_HAND);
		if (f.has(Frame.SWING_OFF)) swing(InteractionHand.OFF_HAND);
		updateSwingTime();

		// 使用中の見た目（食べる・弓を引く・盾など）
		boolean usingMain = f.has(Frame.USING_MAIN), usingOff = f.has(Frame.USING_OFF);
		if (usingMain || usingOff) {
			InteractionHand hand = usingMain ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
			if (!isUsingItem() || getUsedItemHand() != hand) {
				if (isUsingItem()) stopUsing();
				startUsingItem(hand);
				setLivingEntityFlag(1, true);
				setLivingEntityFlag(2, hand == InteractionHand.OFF_HAND);
			}
			if (useItemRemaining > 1) useItemRemaining--;
		} else if (isUsingItem()) {
			stopUsing();
		}

		// 歩きアニメーション・マントなど（移動量から）
		Vec3 delta = new Vec3(nx - old.x, ny - old.y, nz - old.z);
		setDeltaMovement(delta);
		calculateEntityAnimation(false);
		avatarState().tick(position(), delta);
		tickCount++;
	}

	/** 持ち替えなどで使用中の見た目を捨てる。 */
	public void stopUsing() {
		stopUsingItem();
		setLivingEntityFlag(1, false);
	}
}
