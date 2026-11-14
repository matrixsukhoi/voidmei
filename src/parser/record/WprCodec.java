package parser.record;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * `.wpr` v2 容器读写（小端）。
 *
 * <pre>
 * offset 0   magic  4B  "WPR1"
 * offset 4   u32       容器版本（= 2）
 * offset 8   u32       meta_len
 * offset 12  u32       group_count（恒为 1；组 0 = 玩家）
 * offset 16  u32       img_len
 * offset 20  u32 × G   csv_len[]
 * 之后        meta JSON | csv | 底图字节
 * </pre>
 *
 * <p>容器格式与 wp8f 完全一致；VoidMei 只写单组（玩家），读取时按 group_count 兼容多组头，
 * 但导出只使用组 0。
 */
public final class WprCodec {
	public static final byte[] MAGIC = { 'W', 'P', 'R', '1' };
	public static final int VERSION = 2;
	private static final int HEADER_LEN = 20;

	private WprCodec() {
	}

	/** 解码结果。 */
	public static final class WprData {
		public RecordMeta meta;
		public String csv;
		public byte[] image;
	}

	/** 把 meta + 组 0 CSV + 底图打包成完整文件字节。 */
	public static byte[] encode(RecordMeta meta, String csv, byte[] image) {
		if (meta == null)
			throw new IllegalArgumentException("meta 不能为空");
		if (csv == null || csv.isEmpty())
			csv = RecordFrame.CSV_HEADER + "\n";
		int frames = countRows(csv);
		meta.frames = frames;

		byte[] metaBytes = buildMetaJson(meta, frames).getBytes(StandardCharsets.UTF_8);
		byte[] csvBytes = csv.getBytes(StandardCharsets.UTF_8);
		byte[] img = image == null ? new byte[0] : image;

		ByteBuffer bb = ByteBuffer.allocate(HEADER_LEN + 4 + metaBytes.length + csvBytes.length + img.length);
		bb.order(ByteOrder.LITTLE_ENDIAN);
		bb.put(MAGIC);
		bb.putInt(VERSION);
		bb.putInt(metaBytes.length);
		bb.putInt(1); // group_count
		bb.putInt(img.length);
		bb.putInt(csvBytes.length);
		bb.put(metaBytes);
		bb.put(csvBytes);
		bb.put(img);
		return bb.array();
	}

	/** 解析完整文件；格式错误抛 IllegalArgumentException，不返回半初始化结果。 */
	public static WprData decode(byte[] data) {
		if (data == null || data.length < HEADER_LEN + 4)
			throw new IllegalArgumentException("文件过短");
		ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
		byte[] magic = new byte[4];
		bb.get(magic);
		for (int i = 0; i < 4; i++) {
			if (magic[i] != MAGIC[i])
				throw new IllegalArgumentException("魔数不是 WPR1");
		}
		int version = bb.getInt();
		if (version != VERSION)
			throw new IllegalArgumentException("不支持的版本: " + version);
		int metaLen = bb.getInt();
		int groupCount = bb.getInt();
		int imgLen = bb.getInt();
		// 组数上限: 容器是外部文件，先挡住恶意超大 group_count 再分配数组
		if (metaLen < 0 || groupCount < 1 || groupCount > 64 || imgLen < 0)
			throw new IllegalArgumentException("头部长度非法");
		if (bb.remaining() < 4L * groupCount)
			throw new IllegalArgumentException("组长度表截断");

		int[] csvLens = new int[groupCount];
		for (int i = 0; i < groupCount; i++) {
			if (bb.remaining() < 4)
				throw new IllegalArgumentException("组长度表截断");
			csvLens[i] = bb.getInt();
			if (csvLens[i] < 0)
				throw new IllegalArgumentException("CSV 长度非法");
		}

		long pos = HEADER_LEN + 4L * groupCount;
		long need = pos + metaLen + imgLen;
		for (int len : csvLens)
			need += len;
		if (need > data.length)
			throw new IllegalArgumentException("段长度越界");

		byte[] metaBytes = new byte[metaLen];
		bb.get(metaBytes);
		byte[] csvBytes = new byte[csvLens[0]];
		bb.get(csvBytes);
		// 多组文件里组 1..N 的数据在组 0 之后、底图之前；导出只取组 0，跳过即可
		for (int i = 1; i < groupCount; i++)
			bb.position(bb.position() + csvLens[i]);
		byte[] img = new byte[imgLen];
		bb.get(img);

		WprData out = new WprData();
		out.meta = parseMeta(new String(metaBytes, StandardCharsets.UTF_8));
		out.csv = new String(csvBytes, StandardCharsets.UTF_8);
		out.image = img;
		out.meta.frames = countRows(out.csv);
		return out;
	}

	/** 数值行数（不含表头与空行）。 */
	public static int countRows(String csv) {
		if (csv == null || csv.isEmpty())
			return 0;
		int n = 0;
		boolean header = true;
		for (String line : csv.split("\n")) {
			if (line.trim().isEmpty())
				continue;
			if (header) {
				header = false;
				continue;
			}
			n++;
		}
		return n;
	}

	private static String buildMetaJson(RecordMeta m, int frames) {
		RecordMeta.MapMeta map = m.map != null ? m.map : new RecordMeta.MapMeta();
		StringBuilder sb = new StringBuilder(768);
		sb.append('{');
		sb.append("\"container\":").append(VERSION).append(',');
		sb.append("\"created_ms\":").append(m.createdMs).append(',');
		sb.append("\"groups\":1,");
		sb.append("\"frames\":").append(frames).append(',');
		sb.append("\"poll_hz\":").append(num(m.pollHz, 3)).append(',');
		sb.append("\"map\":{");
		sb.append("\"width_m\":").append(num(map.widthM, 7)).append(',');
		sb.append("\"height_m\":").append(num(map.heightM, 7)).append(',');
		sb.append("\"min_x_m\":").append(num(map.minXM, 7)).append(',');
		sb.append("\"min_y_m\":").append(num(map.minYM, 7)).append(',');
		sb.append("\"grid_zero\":[").append(num(map.gridZero != null && map.gridZero.length > 0 ? map.gridZero[0] : 0, 7))
				.append(',').append(num(map.gridZero != null && map.gridZero.length > 1 ? map.gridZero[1] : 0, 7)).append("],");
		sb.append("\"grid_steps\":[").append(num(map.gridSteps != null && map.gridSteps.length > 0 ? map.gridSteps[0] : 0, 7))
				.append(',').append(num(map.gridSteps != null && map.gridSteps.length > 1 ? map.gridSteps[1] : 0, 7)).append("],");
		sb.append("\"img_w\":").append(map.imgW).append(',');
		sb.append("\"img_h\":").append(map.imgH).append(',');
		sb.append("\"img_mime\":\"").append(jsonEscape(map.imgMime)).append("\",");
		// wp8f 忽略这两个额外字段；VoidMei 导出用它们算物理距离
		sb.append("\"grid_size_x\":").append(num(map.gridSizeX, 7)).append(',');
		sb.append("\"grid_size_y\":").append(num(map.gridSizeY, 7));
		sb.append("},");
		sb.append("\"generator\":\"").append(jsonEscape(m.generator)).append("\",");
		sb.append("\"aircraft\":\"").append(jsonEscape(m.aircraft)).append("\",");
		sb.append("\"group_info\":[{\"aircraft\":\"").append(jsonEscape(m.aircraft))
				.append("\",\"frames\":").append(frames).append("}]");
		sb.append('}');
		return sb.toString();
	}

	private static RecordMeta parseMeta(String json) {
		RecordMeta m = new RecordMeta();
		m.createdMs = (long) numField(json, "created_ms", 0);
		m.pollHz = numField(json, "poll_hz", 0);
		m.aircraft = strField(json, "aircraft", "");
		m.generator = strField(json, "generator", "VoidMei");
		RecordMeta.MapMeta map = m.map;
		map.widthM = numField(json, "width_m", 0);
		map.heightM = numField(json, "height_m", 0);
		map.minXM = numField(json, "min_x_m", 0);
		map.minYM = numField(json, "min_y_m", 0);
		map.gridSizeX = numField(json, "grid_size_x", 0);
		map.gridSizeY = numField(json, "grid_size_y", 0);
		map.imgW = (int) numField(json, "img_w", 0);
		map.imgH = (int) numField(json, "img_h", 0);
		map.imgMime = strField(json, "img_mime", "");
		map.gridZero = arrField(json, "grid_zero");
		map.gridSteps = arrField(json, "grid_steps");
		return m;
	}

	private static final Pattern NUM_TPL = Pattern.compile("\"%s\"\\s*:\\s*(-?[0-9.eE+]+)");
	private static final Pattern STR_TPL = Pattern.compile("\"%s\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
	private static final Pattern ARR_TPL = Pattern.compile(
			"\"%s\"\\s*:\\s*\\[\\s*(-?[0-9.eE+]+)\\s*,\\s*(-?[0-9.eE+]+)\\s*\\]");

	private static double numField(String json, String key, double def) {
		Matcher m = Pattern.compile(String.format(NUM_TPL.pattern(), Pattern.quote(key))).matcher(json);
		if (!m.find())
			return def;
		try {
			return Double.parseDouble(m.group(1));
		} catch (NumberFormatException e) {
			return def;
		}
	}

	private static String strField(String json, String key, String def) {
		Matcher m = Pattern.compile(String.format(STR_TPL.pattern(), Pattern.quote(key))).matcher(json);
		if (!m.find())
			return def;
		return jsonUnescape(m.group(1));
	}

	private static double[] arrField(String json, String key) {
		Matcher m = Pattern.compile(String.format(ARR_TPL.pattern(), Pattern.quote(key))).matcher(json);
		if (!m.find())
			return new double[] { 0, 0 };
		try {
			return new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)) };
		} catch (NumberFormatException e) {
			return new double[] { 0, 0 };
		}
	}

	private static String num(double v, int decimals) {
		return String.format(Locale.ROOT, "%." + decimals + "f", RecordFrame.fin(v));
	}

	private static String jsonEscape(String s) {
		if (s == null)
			return "";
		StringBuilder sb = new StringBuilder(s.length() + 8);
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch (c) {
			case '"':
				sb.append("\\\"");
				break;
			case '\\':
				sb.append("\\\\");
				break;
			case '\n':
				sb.append("\\n");
				break;
			case '\r':
				sb.append("\\r");
				break;
			case '\t':
				sb.append("\\t");
				break;
			default:
				if (c < 0x20)
					sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
				else
					sb.append(c);
			}
		}
		return sb.toString();
	}

	private static String jsonUnescape(String s) {
		if (s == null)
			return "";
		StringBuilder sb = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c != '\\' || i + 1 >= s.length()) {
				sb.append(c);
				continue;
			}
			char n = s.charAt(++i);
			switch (n) {
			case '"':
				sb.append('"');
				break;
			case '\\':
				sb.append('\\');
				break;
			case 'n':
				sb.append('\n');
				break;
			case 'r':
				sb.append('\r');
				break;
			case 't':
				sb.append('\t');
				break;
			case 'u':
				if (i + 4 < s.length()) {
					try {
						sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
						i += 4;
					} catch (NumberFormatException e) {
						sb.append('u');
					}
				} else {
					sb.append('u');
				}
				break;
			default:
				sb.append(n);
			}
		}
		return sb.toString();
	}
}
