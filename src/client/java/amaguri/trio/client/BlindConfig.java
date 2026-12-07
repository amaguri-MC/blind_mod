package amaguri.trio.client;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.fabricmc.loader.api.FabricLoader;

/**
 * このMOD独自の設定（司令塔所有）。config/blind_mod.json に保存。
 * マウス係が視点主へ送るマウス移動量の倍率。視点主の側の感度設定とは別に、送る前に掛ける。
 */
public final class BlindConfig {
	private BlindConfig() {}

	public static final double MIN = 0.05, MAX = 2.0;

	/** 視点主が画面を開いていないとき（視点を回す）の倍率。1.0 = 生の移動量。 */
	public static double viewSens = 0.5;
	/** 視点主がクラフト画面などを開いているとき（カーソルを動かす）の倍率。 */
	public static double cursorSens = 0.5;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static final class Data { double viewSens = 0.5; double cursorSens = 0.5; }

	private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("blind_mod.json"); }

	public static void load() {
		try {
			Path f = file();
			if (!Files.exists(f)) return;
			try (Reader r = Files.newBufferedReader(f)) {
				Data d = GSON.fromJson(r, Data.class);
				if (d != null) { viewSens = clamp(d.viewSens); cursorSens = clamp(d.cursorSens); }
			}
		} catch (Exception ignored) {}
	}

	public static void save() {
		try {
			Data d = new Data();
			d.viewSens = viewSens; d.cursorSens = cursorSens;
			Files.createDirectories(file().getParent());
			try (Writer w = Files.newBufferedWriter(file())) { GSON.toJson(d, w); }
		} catch (Exception ignored) {}
	}

	public static double clamp(double v) { return Math.max(MIN, Math.min(MAX, v)); }
}
