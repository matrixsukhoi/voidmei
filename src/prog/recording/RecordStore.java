package prog.recording;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import prog.config.ConfigProvider;
import prog.util.Logger;

/**
 * `records/` 目录管理：命名、查找最近一局、保留策略。
 *
 * <p>只认 `.wpr`；老版本留下的 `.csv` 不碰、也不参与保留策略。
 */
public final class RecordStore {
	public static final String DIR = "records";
	public static final String EXT = ".wpr";

	/** 保留策略默认值。 */
	public static final int DEFAULT_MAX_FILES = 100;
	public static final int DEFAULT_MAX_SIZE_MB = 2048;

	private RecordStore() {
	}

	public static File recordsDir() {
		return new File(DIR);
	}

	public static File latestRecord() {
		List<File> files = listWpr();
		File best = null;
		for (File f : files) {
			if (best == null || f.lastModified() > best.lastModified()
					|| (f.lastModified() == best.lastModified() && f.getName().compareTo(best.getName()) > 0))
				best = f;
		}
		return best;
	}

	/** 记录文件名列表，按修改时间从新到旧（下拉框用）。 */
	public static String[] listRecordNames() {
		List<File> files = listWpr();
		Collections.sort(files, new Comparator<File>() {
			@Override
			public int compare(File a, File b) {
				int c = Long.compare(b.lastModified(), a.lastModified());
				return c != 0 ? c : b.getName().compareTo(a.getName());
			}
		});
		String[] out = new String[files.size()];
		for (int i = 0; i < files.size(); i++)
			out[i] = files.get(i).getName();
		return out;
	}

	/** 配置里存的是文件名；只接受 records/ 下的 .wpr，拒绝路径穿越。 */
	public static File resolveRecord(String name) {
		if (name == null || name.trim().isEmpty())
			return null;
		String n = name.trim();
		if (!n.toLowerCase(Locale.ROOT).endsWith(EXT))
			return null;
		if (!new File(n).getName().equals(n))
			return null;
		File f = new File(recordsDir(), n);
		return f.isFile() ? f : null;
	}

	/** 记录文件名：`<机型>_<yyyyMMdd_HHmmss>.wpr`；重名时加序号。 */
	public static File newRecordFile(String aircraft, long createdMs) {
		File dir = recordsDir();
		if (!dir.exists())
			dir.mkdirs();
		String safe = safeName(aircraft);
		String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date(createdMs));
		File f = new File(dir, safe + "_" + stamp + EXT);
		int i = 2;
		while (f.exists())
			f = new File(dir, safe + "_" + stamp + "_" + (i++) + EXT);
		return f;
	}

	/** 机型名去掉路径/非法字符，避免文件名注入。 */
	public static String safeName(String aircraft) {
		if (aircraft == null || aircraft.trim().isEmpty())
			return "Unknown";
		String s = aircraft.trim();
		StringBuilder sb = new StringBuilder(s.length());
		for (int i = 0; i < s.length() && sb.length() < 40; i++) {
			char c = s.charAt(i);
			if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
					|| c == '_' || c == '-')
				sb.append(c);
			else
				sb.append('_');
		}
		return sb.length() == 0 ? "Unknown" : sb.toString();
	}

	/** 清理上次崩溃留下的半截 `.tmp`；只删 10 分钟前的，避免误删另一个实例正在写的文件。 */
	public static void cleanupTemp() {
		File[] files = recordsDir().listFiles();
		if (files == null)
			return;
		long now = System.currentTimeMillis();
		for (File f : files) {
			if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(EXT + ".tmp")
					&& now - f.lastModified() > 10 * 60 * 1000L) {
				if (f.delete())
					Logger.info("RecordStore", "清理未完成的记录: " + f.getName());
			}
		}
	}

	/** 按"最近 N 个 / 总大小上限"删最旧的记录；先到先删，至少保留刚写入的那份。 */
	public static void enforceRetention(File justWritten, ConfigProvider config) {
		int maxFiles = intConfig(config, "recordMaxFiles", DEFAULT_MAX_FILES);
		int maxSizeMb = intConfig(config, "recordMaxSizeMB", DEFAULT_MAX_SIZE_MB);
		if (maxFiles < 1)
			maxFiles = 1;
		if (maxSizeMb < 1)
			maxSizeMb = 1;

		List<File> files = listWpr();
		Collections.sort(files, new Comparator<File>() {
			@Override
			public int compare(File a, File b) {
				int c = Long.compare(a.lastModified(), b.lastModified());
				return c != 0 ? c : a.getName().compareTo(b.getName());
			}
		});
		long total = 0;
		for (File f : files)
			total += f.length();

		long limitBytes = maxSizeMb * 1024L * 1024L;
		int idx = 0;
		while ((files.size() - idx > maxFiles || total > limitBytes) && idx < files.size()) {
			File f = files.get(idx);
			idx++;
			if (justWritten != null && f.getAbsoluteFile().equals(justWritten.getAbsoluteFile()))
				continue; // 刚写完的这份永远保留
			long len = f.length();
			if (f.delete()) {
				total -= len;
				Logger.info("RecordStore", "保留策略删除旧记录: " + f.getName());
			}
		}
	}

	private static List<File> listWpr() {
		List<File> out = new ArrayList<>();
		File[] files = recordsDir().listFiles();
		if (files == null)
			return out;
		for (File f : files) {
			if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(EXT))
				out.add(f);
		}
		return out;
	}

	private static int intConfig(ConfigProvider config, String key, int def) {
		if (config == null)
			return def;
		try {
			String s = config.getConfig(key);
			return s == null || s.trim().isEmpty() ? def : Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return def;
		}
	}
}
