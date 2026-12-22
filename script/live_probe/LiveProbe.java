import java.io.FileWriter;
import java.io.PrintWriter;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;

/**
 * 运行中 VoidMei JVM 的只读状态探针（由 AttachProbe 通过 JDK8 Attach API 载入）。
 * 界面、告警、记录都只读 Frame，所以把最新一份 Frame 和各窗口的状态打出来就够排障了。
 * 用法见 CLAUDE.md「运行中 JVM 状态探针」。
 *
 * 目标 JVM 按 Agent-Class 类名缓存已加载的 agent 类。改了本文件后再次 attach
 * 同名 LiveProbe 不会重载；需换一个新类名（连同 MANIFEST.MF 的 Agent-Class）或重启目标进程。
 */
public class LiveProbe {
	public static void agentmain(String output, Instrumentation inst) {
		StringBuilder out = new StringBuilder();
		try {
			out.append("==== ").append(new SimpleDateFormat("HH:mm:ss.SSS").format(new Date())).append(" ====\n");
			Object controller = Class.forName("prog.Application", true, ClassLoader.getSystemClassLoader())
					.getField("ctr").get(null);
			if (controller == null) {
				out.append("还没有 Controller\n");
			} else {
				Object game = get(controller, "game");
				out.append("模式: ").append(game == null ? "设置界面, 预览 " + get(controller, "previewing") : "游戏").append('\n');
				overlays(out, get(controller, "overlays"));
				if (game != null) {
					Object service = get(game, "service");
					frame(out, get(service, "frame"));
					sounds(out, get(game, "alerts"));
					Object http = get(service, "http");
					out.append("state 原文: ").append(oneLine(get(http, "strState"))).append('\n');
					out.append("indicators 原文: ").append(oneLine(get(http, "strIndic"))).append('\n');
				}
			}
		} catch (Throwable t) {
			out.append("PROBE ERROR: ").append(t).append('\n');
		}
		try (PrintWriter w = new PrintWriter(new FileWriter(output, true))) {
			w.print(out);
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	private static void overlays(StringBuilder out, Object manager) throws Exception {
		for (Map.Entry<?, ?> e : ((Map<?, ?>) get(manager, "entries")).entrySet()) {
			Object window = get(e.getValue(), "instance");
			out.append("窗口 ").append(e.getKey()).append(": ")
					.append(window == null ? "未打开" : ((java.awt.Component) window).isVisible() ? "可见" : "隐藏")
					.append(", 用户要看 ").append(get(e.getValue(), "wanted"));
			if (get(e.getValue(), "lastError") != null)
				out.append(", 出错 ").append(get(e.getValue(), "lastError"));
			out.append('\n');
		}
	}

	private static void frame(StringBuilder out, Object frame) throws Exception {
		long age = System.currentTimeMillis() - (Long) get(frame, "timeMs");
		out.append("Frame: ").append(age).append(" ms 前");
		for (String name : new String[] { "phase", "aircraft", "fm", "mapGrid", "mapPoll", "alerts" })
			out.append(", ").append(name).append('=').append(get(frame, name));
		out.append('\n');
		Class<?> var = Class.forName("prog.frame.Var", true, frame.getClass().getClassLoader());
		Method read = frame.getClass().getMethod("get", var);
		for (Object v : var.getEnumConstants())
			out.append("  ").append(v).append(" = ").append(read.invoke(frame, v)).append('\n');
	}

	private static void sounds(StringBuilder out, Object player) throws Exception {
		long now = System.currentTimeMillis();
		for (Map.Entry<?, ?> e : ((Map<?, ?>) get(player, "sounds")).entrySet()) {
			long last = (Long) get(e.getValue(), "lastPlayed");
			if (last > 0)
				out.append("语音 ").append(e.getKey()).append(": ").append(now - last).append(" ms 前播放\n");
		}
	}

	private static String oneLine(Object text) {
		return String.valueOf(text).replaceAll("\\s+", " ");
	}

	private static Object get(Object target, String name) throws Exception {
		for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
			try {
				Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				return f.get(target);
			} catch (NoSuchFieldException e) {
				// 到父类里找
			}
		}
		throw new NoSuchFieldException(target.getClass() + "." + name);
	}
}
