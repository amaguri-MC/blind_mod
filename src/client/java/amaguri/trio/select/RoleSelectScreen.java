package amaguri.trio.select;

import java.util.List;

import amaguri.trio.common.Role;
import amaguri.trio.common.TrioNet.SelectRolePayload;
import amaguri.trio.common.TrioNet.StatusPayload;
import amaguri.trio.operator.OperatorState;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/**
 * 役割選択画面（バラエティ番組風: 不透明パネル・太い縁・極太文字）。
 * 完全名 amaguri.trio.select.RoleSelectScreen（視点主ロック処理がこの名前で判定する）。
 */
public final class RoleSelectScreen extends Screen {
	private static final Role[] ROLES = { Role.VIEWER, Role.MOUSE, Role.KEYBOARD };
	private static final String[] DESC = {
			"見えるけど動かせない", "見えないけどマウスで操作", "見えないけどキーで操作" };
	private static final int[] COL = { 0xFFFFD700, 0xFF29B6F6, 0xFFFF4FA3 };
	private static final int[] COL_DARK = { 0xFFB8860B, 0xFF0B6FA0, 0xFFB01D68 };
	private static final int INK = 0xFF1A1030;
	private static final int WHITE = 0xFFFFFFFF;

	private final float[] lift = new float[4];
	private long lastNano = System.nanoTime();
	private StatusPayload seen;
	private long seenNano = System.nanoTime();

	// レイアウト（毎フレーム計算）
	private int px0, pw, py, ph, gap, bx, by, bw, bh;

	public RoleSelectScreen() {
		super(Component.literal("役割選択"));
	}

	@Override public boolean isPauseScreen() { return false; }
	@Override public boolean shouldCloseOnEsc() { return true; }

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
		if (s.yourRole() == ROLES[i].id) return 1;
		if (!nameOf(s, i).isEmpty()) return 2;
		if (i == 0 && cooldownLeft(s) > 0) return 3;
		return 0;
	}

	private void choose(int roleId) {
		ClientPlayNetworking.send(new SelectRolePayload(roleId));
		onClose();
	}

	private void layout() {
		gap = Math.max(8, width / 60);
		pw = Math.min(230, (width - gap * 4) / 3);
		ph = Math.min(height - 90, Math.max(120, (int) (height * 0.62f)));
		px0 = (width - (pw * 3 + gap * 2)) / 2;
		py = Math.max(36, (height - ph) / 2 - 8);
		bw = 120; bh = 22;
		bx = (width - bw) / 2;
		by = Math.min(height - bh - 6, py + ph + 14);
	}

	private int panelX(int i) { return px0 + i * (pw + gap); }

	private int panelAt(double mx, double my) {
		for (int i = 0; i < 3; i++) {
			int x = panelX(i);
			if (mx >= x && mx < x + pw && my >= py - 8 && my < py + ph) return i;
		}
		return -1;
	}

	private boolean onNoneButton(double mx, double my) {
		return mx >= bx && mx < bx + bw && my >= by && my < by + bh;
	}

	// ---- 入力 ----

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
		if (e.button() == 0) {
			layout();
			StatusPayload s = OperatorState.status;
			if (onNoneButton(e.x(), e.y())) { choose(-1); return true; }
			int i = panelAt(e.x(), e.y());
			if (i >= 0 && s != null) {
				int st = stateOf(s, i);
				if (st == 0 || st == 1) { choose(ROLES[i].id); }
				return true;
			}
		}
		return super.mouseClicked(e, dbl);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		int k = e.key();
		if (k == InputConstants.KEY_ESCAPE) { onClose(); return true; }
		if (k == InputConstants.KEY_0) { choose(-1); return true; }
		int i = k == InputConstants.KEY_1 ? 0 : k == InputConstants.KEY_2 ? 1 : k == InputConstants.KEY_3 ? 2 : -1;
		if (i >= 0) {
			StatusPayload s = OperatorState.status;
			if (s != null) {
				int st = stateOf(s, i);
				if (st == 0 || st == 1) choose(ROLES[i].id);
			}
			return true;
		}
		return super.keyPressed(e);
	}

	// ---- 描画 ----

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float pt) {
		g.fill(0, 0, width, height, 0xFF2B1A66);
		// 斜めストライプ（番組セット風）
		for (int r = 0; r < height; r += 2) {
			for (int k = -2; k < width / 60 + 3; k++) {
				int x = k * 60 + (r / 2) % 60 - (height - r) / 4;
				if (x + 24 > 0 && x < width) g.fill(Math.max(0, x), r, Math.min(width, x + 24), r + 2, 0xFF33217A);
			}
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
		super.extractRenderState(g, mx, my, pt);
		layout();
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - lastNano) / 1e9f);
		lastNano = now;

		StatusPayload s = OperatorState.status;
		if (s != seen) { seen = s; seenNano = now; }

		// タイトル帯
		int tw = Math.min(width - 20, 330);
		int tx = (width - tw) / 2;
		box(g, tx, 6, tw, 26, 0xFFE53935, INK, 3);
		bold(g, "役割を選べ！", width / 2, 11, 2f, WHITE, INK, 1);

		if (s == null) {
			bold(g, "サーバーの情報を待っています…", width / 2, height / 2 - 6, 1.6f, WHITE, INK, 1);
			noneButton(g, mx, my, null);
			return;
		}

		int hov = panelAt(mx, my);
		for (int i = 0; i < 3; i++) {
			int st = stateOf(s, i);
			boolean can = st == 0 || st == 1;
			float target = (i == hov && can) ? 8f : (st == 1 ? 3f : 0f);
			lift[i] += (target - lift[i]) * Math.min(1f, dt * 14f);
			panel(g, s, i, st, i == hov && can);
		}
		noneButton(g, mx, my, s);
		bold(g, "クリック または 1 2 3 キーで決定   0 = 役割なし   ESC = 閉じる", width / 2, Math.min(height - 12, by + bh + 6), 1f, WHITE, INK, 1);
	}

	private void panel(GuiGraphicsExtractor g, StatusPayload s, int i, int st, boolean hover) {
		int x = panelX(i);
		int y = py - Math.round(lift[i]);
		boolean dim = st == 2 || st == 3;
		int body = dim ? 0xFF4A4458 : COL[i];
		int edge = dim ? 0xFF1A1724 : INK;
		int thick = st == 1 ? 6 : 4;

		if (hover) box(g, x - 4, y - 4, pw + 8, ph + 8, WHITE, WHITE, 0); // 光る外枠
		if (st == 1) box(g, x - 7, y - 7, pw + 14, ph + 14, 0xFFFFFFFF, 0xFFE53935, 3); // 選択中の強調枠
		box(g, x, y, pw, ph, body, edge, thick);

		int ic = dim ? 0xFF8A849A : INK;
		int cx = x + pw / 2;
		// 役名
		bold(g, ROLES[i].jaName, cx, y + thick + 6, nameScale(ROLES[i].jaName), dim ? 0xFFBDB8CC : WHITE, edge, 1);
		// アイコン
		int iy = y + thick + 6 + 22;
		int isz = Math.min(ph / 3, pw - 40);
		icon(g, i, cx, iy + isz / 2, isz, ic, dim ? 0xFF4A4458 : WHITE);
		// ひとこと説明
		float ds = 1.4f;
		int dy = iy + isz + 8;
		List<FormattedCharSequence> lines = font.split(FormattedText.of(DESC[i]), (int) ((pw - 16) / ds));
		var pose = g.pose();
		for (FormattedCharSequence ln : lines) {
			pose.pushMatrix();
			pose.translate(cx - font.width(ln) * ds / 2f, dy);
			pose.scale(ds, ds);
			g.text(font, ln, 0, 0, dim ? 0xFFBDB8CC : INK, false);
			pose.popMatrix();
			dy += Math.round(9 * ds) + 1;
		}
		// 名前札（下）
		String nm = nameOf(s, i);
		int ny = y + ph - thick - 40;
		box(g, x + 10, ny, pw - 20, 30, dim ? 0xFF2A2636 : WHITE, edge, 2);
		if (nm.isEmpty()) {
			bold(g, "空き", cx, ny + 8, 1.5f, 0xFF8A849A, dim ? 0xFF2A2636 : WHITE, 0);
		} else {
			float sc = Math.min(1.6f, (pw - 28f) / Math.max(1, font.width(nm)));
			bold(g, nm, cx, ny + 15 - Math.round(4 * sc), sc, dim ? 0xFFBDB8CC : INK, dim ? 0xFF2A2636 : WHITE, 0);
		}
		// 状態バッジ
		if (st == 1) {
			box(g, x + 8, y - 12 + 0, pw - 16, 20, 0xFFE53935, INK, 3);
			bold(g, "選択中！", cx, y - 8, 1.5f, WHITE, INK, 1);
		} else if (st == 3) {
			int left = cooldownLeft(s);
			box(g, x + 8, y + ph / 2 - 20, pw - 16, 40, 0xFF1A1724, 0xFFFFFFFF, 2);
			bold(g, "あと " + (left / 60) + ":" + String.format("%02d", left % 60), cx, y + ph / 2 - 9, 2f, 0xFFFFD700, INK, 1);
		} else if (st == 2) {
			box(g, x + 8, y + ph / 2 - 12, pw - 16, 24, 0xFF1A1724, 0xFFFFFFFF, 2);
			bold(g, "使用中", cx, y + ph / 2 - 6, 1.5f, WHITE, INK, 1);
		}
		// キー番号
		bold(g, String.valueOf(i + 1), x + 14, y + thick + 4, 1.2f, dim ? 0xFF8A849A : WHITE, edge, 1);
	}

	private float nameScale(String s) {
		float sc = 2.6f;
		while (sc > 1.2f && font.width(s) * sc > pw - 24) sc -= 0.2f;
		return sc;
	}

	private void noneButton(GuiGraphicsExtractor g, int mx, int my, StatusPayload s) {
		boolean hv = onNoneButton(mx, my);
		boolean cur = s != null && s.yourRole() < 0;
		if (hv) box(g, bx - 3, by - 3, bw + 6, bh + 6, WHITE, WHITE, 0);
		box(g, bx, by, bw, bh, cur ? 0xFFE53935 : 0xFF8E8AA3, INK, 3);
		bold(g, cur ? "役割なし（選択中）" : "役割なし", bx + bw / 2, by + 7, 1f, WHITE, INK, 1);
	}

	// ---- 図形・文字 ----

	/** 縁つきの不透明な箱（thick = 縁の太さ）。 */
	private static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int edge, int thick) {
		if (thick > 0) g.fill(x, y, x + w, y + h, edge);
		g.fill(x + thick, y + thick, x + w - thick, y + h - thick, fill);
		if (thick > 0) { // 内側に明るいハイライト帯
			g.fill(x + thick, y + thick, x + w - thick, y + thick + 2, 0x55FFFFFF);
		}
	}

	/** 極太の縁取り文字。x は中央基準（align 0=左基準）。 */
	private void bold(GuiGraphicsExtractor g, String str, int x, int y, float scale, int col, int edge, int center) {
		float tw = font.width(str) * scale;
		float ax = center == 1 ? x - tw / 2f : x - tw / 2f;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(ax, y);
		pose.scale(scale, scale);
		float t = Math.max(0.6f, 1f / scale * 1.2f);
		float[][] d = { { -t, 0 }, { t, 0 }, { 0, -t }, { 0, t }, { -t, -t }, { t, t }, { -t, t }, { t, -t } };
		for (float[] o : d) {
			pose.pushMatrix();
			pose.translate(o[0], o[1]);
			g.text(font, str, 0, 0, edge, false);
			pose.popMatrix();
		}
		g.text(font, str, 0, 0, col, false);
		pose.pushMatrix();
		pose.translate(0.5f, 0f);
		g.text(font, str, 0, 0, col, false); // 二重打ちで太く
		pose.popMatrix();
		pose.popMatrix();
	}

	/** 0=目 1=マウス 2=キーボード。(cx,cy) 中心、sz 一辺。 */
	private static void icon(GuiGraphicsExtractor g, int kind, int cx, int cy, int sz, int ink, int paper) {
		int r = sz / 2;
		if (kind == 0) { // 目
			int a = Math.min(r, 40), b = Math.max(6, a * 5 / 8);
			for (int dy = -b; dy <= b; dy++) {
				int half = (int) (a * (1.0 - (double) dy * dy / ((double) b * b)) + a * 0.15);
				half = Math.min(a, Math.max(0, half));
				g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, ink);
			}
			int in = Math.max(2, b - 3);
			for (int dy = -in; dy <= in; dy++) {
				int half = (int) (Math.max(0, a - 3) * (1.0 - (double) dy * dy / ((double) in * in)));
				g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, paper);
			}
			int pr = Math.max(3, b * 2 / 3);
			for (int dy = -pr; dy <= pr; dy++) {
				int half = (int) Math.sqrt((double) pr * pr - (double) dy * dy);
				g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, ink);
			}
			g.fill(cx - pr / 3 - 1, cy - pr / 2 - 1, cx - pr / 3 + 2, cy - pr / 2 + 2, paper);
		} else if (kind == 1) { // マウス
			int w = Math.max(14, sz * 5 / 10), h = Math.max(20, sz * 8 / 10);
			int x0 = cx - w / 2, y0 = cy - h / 2;
			g.fill(x0 + 3, y0, x0 + w - 3, y0 + h, ink);
			g.fill(x0, y0 + 3, x0 + w, y0 + h - 3, ink);
			g.fill(x0 + 3, y0 + 3, x0 + w - 3, y0 + h / 2 - 1, paper);
			g.fill(cx - 1, y0 + 3, cx + 1, y0 + h / 2, ink);
			g.fill(x0 + 3, y0 + h / 2 - 1, x0 + w - 3, y0 + h / 2 + 1, ink);
			g.fill(cx - 2, y0 + 5, cx + 2, y0 + 5 + Math.max(4, h / 6), ink);
		} else { // キーボード
			int w = Math.max(28, sz), h = Math.max(18, sz * 6 / 10);
			int x0 = cx - w / 2, y0 = cy - h / 2;
			g.fill(x0, y0, x0 + w, y0 + h, ink);
			int rows = 3, cols = 6, pad = 3;
			int kw = (w - pad * (cols + 1)) / cols, kh = (h - pad * (rows + 2) - 3) / (rows + 1);
			for (int rr = 0; rr < rows; rr++)
				for (int c = 0; c < cols; c++) {
					int kx = x0 + pad + c * (kw + pad), ky = y0 + pad + rr * (kh + pad);
					g.fill(kx, ky, kx + kw, ky + kh, paper);
				}
			int sy = y0 + pad + rows * (kh + pad);
			g.fill(x0 + pad + kw + pad, sy, x0 + w - pad - kw - pad, sy + kh, paper);
		}
	}
}
