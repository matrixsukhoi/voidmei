package prog.frame;

/** 与游戏的会话阶段。全程序只由 {@link #next} 决定, 其他地方不得自行推断。 */
public enum Phase {
	/** 连不上 8111 */
	OFFLINE,
	/** 已连上, 但没有在飞的飞机: 机库、选机、载入、坦克 */
	WAITING,
	/** 在局内, 但地图上没有玩家图标: 阵亡、观战, 或刚出生还没等到地图确认 */
	DEAD,
	/** 在局内且存活, 包括停机维修 */
	FLYING;

	/** 局内: 面板打开、数据有效 */
	public boolean inSession() {
		return this == FLYING || this == DEAD;
	}

	/**
	 * @param connected 本轮拿到了 8111 应答
	 * @param hasPlane  应答里是一架飞机 (两个端点都有效且不是 DUMMY_PLANE 占位)
	 * @param powered   发动机有转速或推力; 只用于判定出生, 局内停机不算退局
	 * @param onMap     地图上有玩家图标
	 */
	public static Phase next(Phase prev, boolean connected, boolean hasPlane, boolean powered, boolean onMap) {
		if (!connected)
			return OFFLINE;
		if (!hasPlane || !(prev.inSession() || powered))
			return WAITING;
		return onMap ? FLYING : DEAD;
	}
}
