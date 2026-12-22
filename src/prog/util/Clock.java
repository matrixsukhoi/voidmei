package prog.util;

/**
 * 轮询循环用的时钟。线上用 {@link #SYSTEM}；离线回放传入手动时钟，
 * 让同一份抓包每次跑出同样的结果。
 */
public interface Clock {

	long millis();

	void sleep(long ms);

	Clock SYSTEM = new Clock() {
		@Override
		public long millis() {
			return System.currentTimeMillis();
		}

		@Override
		public void sleep(long ms) {
			ExceptionHelper.sleepQuietly(ms);
		}
	};
}
