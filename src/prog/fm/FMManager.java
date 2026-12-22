package prog.fm;

import java.util.HashSet;
import java.util.Set;

import prog.event.UIStateBus;
import prog.event.UIStateEvents;
import prog.util.Logger;

/**
 * 当前飞机的 FM（单例）。
 *
 * <p>加载在调用线程上同步完成：单机型解析约 20ms，不值得为它引入"目标已换、
 * 句柄还是旧机"的中间态。{@link #identify} 返回时句柄必然属于该机型，
 * 因此不存在加载中状态，调用方也不用防旧机残留。
 *
 * <p>同名去重与负缓存仍然保留：坏机型每个会话只碰一次磁盘（issue #55）。
 */
public final class FMManager {

	private static final FMManager INSTANCE = new FMManager();

	public static FMManager getInstance() {
		return INSTANCE;
	}

	private FMManager() {
	}

	/** 当前句柄，只整体替换 */
	private volatile FMHandle current = FMHandle.UNRESOLVED;
	/** 当前识别目标（规范化小写）；null = 会话外 */
	private volatile String currentTarget;
	/** 确认缺失或损坏的机型，不再重试 */
	private final Set<String> broken = new HashSet<>();

	/** 当前 FM 句柄，永不为 null；未识别时是 {@link FMHandle#UNRESOLVED} */
	public FMHandle current() {
		return current;
	}

	/** 当前识别目标名（规范化小写）；未识别返回 null */
	public String currentTargetName() {
		return currentTarget;
	}

	/**
	 * 识别机型并返回它的句柄。目标未变时零成本，可每轮调用。
	 *
	 * @param planeName 机型名（大小写/空白不限）；null 或空串不改变当前状态
	 */
	public FMHandle identify(String planeName) {
		if (planeName == null || planeName.isEmpty())
			return current;
		String name = planeName.toLowerCase().trim();
		if (name.equals(currentTarget))
			return current;

		// 游戏循环与启动探测线程可能同时识别，串行加载
		FMHandle handle;
		synchronized (this) {
			if (name.equals(currentTarget))
				return current;
			boolean loaded = name.equals(current.name) && current.hasFM();
			handle = loaded ? current : resolve(name);
			// 先换句柄再换目标: 上面不加锁的比较才不会拿到旧机的句柄
			current = handle;
			currentTarget = name;
			if (loaded)
				return handle; // 退局后重进同一机型
		}
		publish(handle);
		return handle;
	}

	private FMHandle resolve(String name) {
		// 坦克/军舰的 type 带路径前缀（如 "tankmodels/..."），FM 不适用而非缺失
		if (name.indexOf('/') >= 0)
			return FMHandle.notAircraft(name);
		if (broken.contains(name))
			return FMHandle.missing(name);
		FMHandle handle = FMLoader.load(name);
		if (handle.isMissingLike())
			broken.add(name);
		return handle;
	}

	/** 会话结束：清目标但保留句柄，重进同一机型不必重新解析 */
	public void clearTarget() {
		currentTarget = null;
	}

	/** data/ 被热替换后调用：旧结论全部作废，并重新加载当前机型 */
	public void dataUpdated() {
		FMHandle handle;
		synchronized (this) {
			broken.clear();
			if (currentTarget == null) {
				// 会话外：丢掉旧数据的句柄，下次识别时重新加载
				current = FMHandle.UNRESOLVED;
				return;
			}
			handle = resolve(currentTarget);
			current = handle;
		}
		publish(handle);
	}

	/** 测试用：回到初始状态 */
	public synchronized void reset() {
		current = FMHandle.UNRESOLVED;
		currentTarget = null;
		broken.clear();
	}

	/** 在锁外、调用线程上同步派发；订阅方碰 Swing 必须自行 invokeLater */
	private void publish(FMHandle handle) {
		Logger.debug("FMManager", "当前 FM: " + handle);
		UIStateBus.getInstance().publish(UIStateEvents.FM_CHANGED, this, handle);
	}
}
