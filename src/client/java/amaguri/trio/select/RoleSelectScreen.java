package amaguri.trio.select;

import amaguri.trio.common.Role;
import amaguri.trio.common.TrioNet;
import amaguri.trio.common.TrioNet.SelectRolePayload;
import amaguri.trio.common.TrioNet.StatusPayload;
import amaguri.trio.operator.OperatorState;
import com.mojang.blaze3d.platform.InputConstants;
import amaguri.trio.client.BlindConfig;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 役割選択画面（バニラの設定画面風: 既定の背景・Button ウィジェット）。
 * 完全名 amaguri.trio.select.RoleSelectScreen（視点主ロック処理がこの名前で判定する）。
 */
public final class RoleSelectScreen extends Screen {
	private static final Role[] ROLES = { Role.VIEWER, Role.MOUSE, Role.KEYBOARD };
	private static final String[] DESC = {
			"見えるけど動かせない", "見えないけどマウスで操作", "見えないけどキーで操作" };
	private static final int BTN_W = 200, BTN_H = 20;
	private int STEP = 24, GAP = 8;

	private final Button[] roleBtns = new Button[3];
	private Button noneBtn;
	private StatusPayload seen;
	private long seenNano = System.nanoTime();
	private int top;

	public RoleSelectScreen() {
		super(Component.literal("役割を選ぶ"));
	}

	@Override public boolean isPauseScreen() { return false; }
	@Override public boolean shouldCloseOnEsc() { return true; }

	@Override
	protected void init() {
		boolean compact = this.height < 230;
		STEP = compact ? 21 : 24;
		GAP = compact ? 4 : 8;
		int need = 3 * STEP + GAP + 2 * STEP + GAP + BTN_H;
		top = Math.max(compact ? 28 : 36, Math.min(this.height / 2 - need / 2 + 6, this.height - 22 - need));
		int x = (this.width - BTN_W) / 2;
		for (int i = 0; i < 3; i++) {
			final int idx = i;
			roleBtns[i] = addRenderableWidget(Button.builder(Component.literal(ROLES[i].jaName), b -> pick(idx))
					.bounds(x, top + i * STEP, BTN_W, BTN_H)
					.tooltip(Tooltip.create(Component.literal(DESC[i])))
					.build());
		}
		int sy = top + 3 * STEP + GAP;
		addRenderableWidget(new SensSlider(x, sy, "マウス係の視点の感度", BlindConfig.viewSens, true,
				"視点主の視点を回す速さ（マウス係のとき）"));
		addRenderableWidget(new SensSlider(x, sy + STEP, "マウス係のカーソルの感度", BlindConfig.cursorSens, false,
				"視点主がクラフト画面などを開いているときのカーソルの速さ（マウス係のとき）"));
		int by = sy + 2 * STEP + GAP;
		int half = (BTN_W - 4) / 2;
		noneBtn = addRenderableWidget(Button.builder(Component.literal("役割なし"), b -> choose(-1))
				.bounds(x, by, half, BTN_H).build());
		addRenderableWidget(Button.builder(Component.literal("閉じる"), b -> onClose())
				.bounds(x + half + 4, by, half, BTN_H).build());
		refresh();
	}

	@Override
	public void removed() {
		BlindConfig.save();
		super.removed();
	}

	/** 感度スライダー（5%〜200%、5%刻み）。 */
	private static final class SensSlider extends AbstractSliderButton {
		private final String label;
		private final boolean view;

		SensSlider(int x, int y, String label, double sens, boolean view, String tip) {
			super(x, y, BTN_W, BTN_H, Component.empty(), (BlindConfig.clamp(sens) - BlindConfig.MIN) / (BlindConfig.MAX - BlindConfig.MIN));
			this.label = label;
			this.view = view;
			setTooltip(Tooltip.create(Component.literal(tip)));
			updateMessage();
		}

		private double sens() {
			double raw = BlindConfig.MIN + this.value * (BlindConfig.MAX - BlindConfig.MIN);
			return BlindConfig.clamp(Math.round(raw * 20.0) / 20.0);
		}

		@Override protected void updateMessage() {
			if (label == null) return; // super コンストラクタから呼ばれる場合
			setMessage(Component.literal(label + ": " + Math.round(sens() * 100) + "%"));
		}

		@Override protected void applyValue() {
			double v = sens();
			this.value = (v - BlindConfig.MIN) / (BlindConfig.MAX - BlindConfig.MIN);
			if (view) BlindConfig.viewSens = v; else BlindConfig.cursorSens = v;
		}
	}

	// ---- 状態 ----

	private static String nameOf(StatusPayload s, int i) {
		return switch (i) { case 0 -> s.viewerName(); case 1 -> s.mouseName(); default -> s.keyboardName(); };
	}

	/** 視点主クールダウンの残り秒（受信した値から、受信してからの経過で減らす）。 */
	private int cooldownLeft(StatusPayload s) {
		if (s.viewerCooldownSec() <= 0) return 0;
		long el = (System.nanoTime() - seenNano) / 1_000_000_000L;
		return (int) Math.max(0, s.viewerCooldownSec() - el);
	}

	/** 0=選べる 1=選択中 2=他人が使用中 3=クールダウン中 */
	private int stateOf(StatusPayload s, int i) {
		if (s.has(ROLES[i])) return 1;
		if (!nameOf(s, i).isEmpty()) return 2;
		if (i == 0 && cooldownLeft(s) > 0) return 3;
		return 0;
	}

	/** ボタンのラベルと有効状態を最新の status に合わせる。 */
	private void refresh() {
		StatusPayload s = OperatorState.status;
		if (s != seen) { seen = s; seenNano = System.nanoTime(); }
		for (int i = 0; i < 3; i++) {
			Button b = roleBtns[i];
			if (b == null) continue;
			String name = ROLES[i].jaName;
			if (s == null) {
				b.setMessage(Component.literal(name));
				b.active = false;
				continue;
			}
			int st = stateOf(s, i);
			boolean shift = Minecraft.getInstance().hasShiftDown();
			boolean full = s.roles().size() >= TrioNet.MAX_ROLES_PER_PLAYER;
			String label;
			boolean act = st == 0 || st == 1;
			switch (st) {
				case 1 -> label = name + " - あなた（選択中）" + (shift ? "（Shift: 外す）" : "");
				case 2 -> label = name + " - " + nameOf(s, i);
				case 3 -> {
					int left = cooldownLeft(s);
					label = name + " - あと " + (left / 60) + ":" + String.format("%02d", left % 60);
				}
				default -> {
					label = name + " - 空き";
					if (shift) {
						if (full) act = false; else label = "＋追加 " + name + " - 空き";
					}
				}
			}
			b.setMessage(Component.literal(label));
			b.active = act;
		}
		if (noneBtn != null) noneBtn.active = s != null;
	}

	private void pick(int i) {
		StatusPayload s = OperatorState.status;
		if (s == null) return;
		int st = stateOf(s, i);
		boolean add = Minecraft.getInstance().hasShiftDown();
		if (add && st == 0 && s.roles().size() >= TrioNet.MAX_ROLES_PER_PLAYER) return;
		if (st == 0 || st == 1) choose(ROLES[i].id, add);
	}

	private void choose(int roleId) { choose(roleId, false); }

	private void choose(int roleId, boolean add) {
		ClientPlayNetworking.send(new SelectRolePayload(roleId, add));
		onClose();
	}

	@Override
	public void tick() {
		super.tick();
		refresh();
	}

	// ---- 入力 ----

	@Override
	public boolean keyPressed(KeyEvent e) {
		int k = e.key();
		if (k == InputConstants.KEY_ESCAPE) { onClose(); return true; }
		if (k == InputConstants.KEY_0) { if (OperatorState.status != null) choose(-1); return true; }
		if (k == InputConstants.KEY_1) { pick(0); return true; }
		if (k == InputConstants.KEY_2) { pick(1); return true; }
		if (k == InputConstants.KEY_3) { pick(2); return true; }
		return super.keyPressed(e);
	}

	// ---- 描画 ----

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
		refresh(); // ラベル（クールダウン残り）を毎フレーム更新
		super.extractRenderState(g, mx, my, pt); // 既定の背景とウィジェット
		g.centeredText(this.font, this.title, this.width / 2, 20, 0xFFFFFFFF);
		int x = (this.width - BTN_W) / 2;
		g.item(new ItemStack(Items.ENDER_EYE), x - 24, top + 2);
		g.item(new ItemStack(Items.NETHER_STAR), x - 24, top + STEP + 2);
		g.item(new ItemStack(Items.BOOK), x - 24, top + 2 * STEP + 2);
		if (OperatorState.status == null) {
			g.centeredText(this.font, "サーバーの情報を待っています…", this.width / 2, top - 14, 0xFFFFFF55);
		}
		g.centeredText(this.font, "1/2/3キーでも選べます　Shift+クリックで2つ目を追加（テスト用）", this.width / 2, this.height - 16, 0xFF808080);
	}
}
