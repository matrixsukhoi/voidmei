package prog.recording;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.SocketAddress;

import javax.imageio.ImageIO;

import prog.util.Logger;
import prog.util.OneShotHttp;

/**
 * 8111 `/map.img` 底图缓存。
 *
 * <p>底图只在记录开始时按需异步拉取，绝不阻塞地图轮询线程；记录结束写盘时如果还没拉到位，
 * 就写一份不带底图的记录（wp8f 回放会退化成网格，不影响轨迹）。同一张地图只拉一次。
 */
public final class MapImageCache {
	/** 一张底图：原始字节 + 像素尺寸 + MIME。 */
	public static final class Image {
		public final byte[] bytes;
		public final int width;
		public final int height;
		public final String mime;

		Image(byte[] bytes, int width, int height, String mime) {
			this.bytes = bytes;
			this.width = width;
			this.height = height;
			this.mime = mime;
		}
	}

	private static volatile Image cached;
	private static volatile String cachedKey = "";
	private static volatile boolean fetching;
	private static volatile long lastFailMs;

	private MapImageCache() {
	}

	/**
	 * 取当前地图的底图；未缓存时触发一次后台拉取并返回 null。
	 *
	 * @param key  地图标识（map_generation + 地图尺寸）
	 * @param dest 当前 8111/9222 地址
	 */
	public static Image get(String key, SocketAddress dest) {
		Image img = cached;
		if (img != null && key.equals(cachedKey))
			return img;
		maybeFetch(key, dest);
		return null;
	}

	private static synchronized void maybeFetch(String key, SocketAddress dest) {
		if (fetching || key == null || key.isEmpty())
			return;
		// 失败后 30 秒内不重复打 8111；底图只是锦上添花，不能变成轮询负担
		if (System.currentTimeMillis() - lastFailMs < 30000)
			return;
		fetching = true;
		final SocketAddress target = dest;
		Thread t = new Thread(() -> {
			try {
				byte[] bytes = OneShotHttp.getBytes("/map.img", target);
				if (bytes == null || bytes.length == 0) {
					lastFailMs = System.currentTimeMillis();
					Logger.debug("MapImageCache", "地图底图不可用（/map.img 返回空）");
					return;
				}
				BufferedImage bi = ImageIO.read(new ByteArrayInputStream(bytes));
				if (bi == null) {
					lastFailMs = System.currentTimeMillis();
					Logger.debug("MapImageCache", "地图底图解码失败（不是图片？）");
					return;
				}
				cached = new Image(bytes, bi.getWidth(), bi.getHeight(), detectMime(bytes));
				cachedKey = key;
				Logger.info("MapImageCache", "地图底图已缓存: " + bi.getWidth() + "x" + bi.getHeight()
						+ ", " + bytes.length + " bytes");
			} catch (Exception e) {
				lastFailMs = System.currentTimeMillis();
				Logger.warn("MapImageCache", "地图底图拉取失败: " + e.getMessage());
			} finally {
				fetching = false;
			}
		}, "MapImageFetcher");
		t.setDaemon(true);
		t.start();
	}

	/** 按文件头识别 MIME；识别不了按 JPEG（8111 实际返回的是 JPEG）。 */
	private static String detectMime(byte[] b) {
		if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G')
			return "image/png";
		if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8)
			return "image/jpeg";
		if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
				&& b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P')
			return "image/webp";
		return "image/jpeg";
	}
}
