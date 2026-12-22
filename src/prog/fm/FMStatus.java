package prog.fm;

/** 一次 FM 识别的结果状态。加载是同步的，因此没有"加载中"。 */
public enum FMStatus {
	/** 尚未识别到机型 */
	UNRESOLVED,
	/** 解析成功，{@link FMHandle#blkx} 可用 */
	READY,
	/** 中央文件不存在，该机型不在数据库中 */
	MISSING,
	/** 中央文件存在，但物理文件缺失或解析失败 */
	CORRUPT,
	/** 坦克/军舰等：FM 不适用而非缺失，不提示用户 */
	NOT_AIRCRAFT
}
