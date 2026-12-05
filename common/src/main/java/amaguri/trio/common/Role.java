package amaguri.trio.common;

/**
 * 役割。id は通信で送る番号。
 * 3人分業モード: VIEWER / MOUSE / KEYBOARD。
 * 当てっこモード: VIEWER = 演者（ふつうに全操作できる）、WATCHER = 観察者（何人でも）。
 */
public enum Role {
	VIEWER(0, "視点主"),
	MOUSE(1, "マウス係"),
	KEYBOARD(2, "キーボード係"),
	/** 当てっこモード専用: 真っ暗な空間で演者の動きだけを見る（操作はしない・送らない）。 */
	WATCHER(3, "観察者");

	public final int id;
	public final String jaName;

	Role(int id, String jaName) { this.id = id; this.jaName = jaName; }

	public static Role byId(int id) {
		for (Role r : values()) if (r.id == id) return r;
		return null;
	}
}
