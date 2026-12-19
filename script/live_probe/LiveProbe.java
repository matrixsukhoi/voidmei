import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * 运行中 VoidMei JVM 的只读状态探针（由 AttachProbe 通过 JDK8 Attach API 载入）。
 * 用法/约束见 CLAUDE.md「运行中 JVM 状态探针」；只读字段，不调用可能改变状态的方法。
 *
 * 注意：目标 JVM 按 Agent-Class 类名缓存已加载的 agent 类。改了本文件后再次 attach
 * 同名 LiveProbe 不会重载新代码；需换一个新类名（连同 MANIFEST.MF 的 Agent-Class）或重启目标进程。
 */
public class LiveProbe {
    public static void agentmain(String args, Instrumentation inst) {
        StringBuilder sb = new StringBuilder();
        try {
            sb.append("==== ").append(new SimpleDateFormat("HH:mm:ss.SSS").format(new Date())).append(" ====\n");
            ClassLoader cl = ClassLoader.getSystemClassLoader();
            Class<?> app = cl.loadClass("prog.Application");
            Object controller = app.getField("ctr").get(null);
            if (controller == null) {
                sb.append("ctr=null\n");
            } else {
                Object service = controller.getClass().getField("S").get(controller);
                if (service == null) {
                    sb.append("S=null\n");
                } else {
                    sb.append("S=").append(service).append("\n");
                    dump(sb, service, "maximumThrRPM");
                    dump(sb, service, "getMaximumRPM");
                    dump(sb, service, "playerLive");
                    dump(sb, service, "playerDeadOnMap");
                    dump(sb, service, "currentTimeMs");
                    dump(sb, service, "timeStamp");
                    dump(sb, service, "lastMainLoopTimeMs");
                    dump(sb, service, "loc");
                    Object st = service.getClass().getField("sState").get(service);
                    dump(sb, st, "flag");
                    dump(sb, st, "valid");
                    dump(sb, st, "RPM");
                    dump(sb, st, "throttle");
                    dump(sb, st, "Ny");
                    dump(sb, st, "IAS");
                    dump(sb, st, "totalThr");
                    dump(sb, st, "heightm");
                    Object indic = service.getClass().getField("sIndic").get(service);
                    dump(sb, indic, "flag");
                    dump(sb, indic, "type");
                    // Service 当前使用的原始 8111 响应，用来对照解析前后的值。
                    Field http = service.getClass().getDeclaredField("httpClient");
                    http.setAccessible(true);
                    Object hc = http.get(service);
                    Field fs = hc.getClass().getDeclaredField("strState");
                    fs.setAccessible(true);
                    Object rawState = fs.get(hc);
                    sb.append("rawStateLen=").append(rawState == null ? -1 : ((String) rawState).length()).append("\n");
                    Field fi = hc.getClass().getDeclaredField("strIndic");
                    fi.setAccessible(true);
                    Object rawIndic = fi.get(hc);
                    sb.append("rawIndicLen=").append(rawIndic == null ? -1 : ((String) rawIndic).length()).append("\n");
                    sb.append("sStateSameRaw=").append(String.valueOf(rawState).replace("\r", "").replace("\n", " ")).append("\n");
                }
            }
            Class<?> fmCls = cl.loadClass("prog.fm.FMManager");
            Method getInstance = fmCls.getMethod("getInstance");
            Object fm = getInstance.invoke(null);
            Method current = fmCls.getMethod("current");
            Object handle = current.invoke(fm);
            sb.append("FMHandle=").append(handle).append(" target=").append(fmCls.getMethod("currentTargetName").invoke(fm)).append("\n");
            if (handle != null) {
                Object name = handle.getClass().getField("name").get(handle);
                sb.append("fm.name=").append(name).append("\n");
                dump(sb, handle, "status");
                Object blkx = handle.getClass().getField("blkx").get(handle);
                if (blkx != null) {
                    dump(sb, blkx, "maxRPM");
                    dump(sb, blkx, "maxAllowedRPM");
                    dump(sb, blkx, "isJet");
                }
            }
            // 语音告警：从 OverlayManager.entries 找到 enableVoiceWarn 实例，读告警冷却/播放时间。
            if (controller != null) {
                try {
                    Field om = controller.getClass().getDeclaredField("overlayManager");
                    om.setAccessible(true);
                    Object omo = om.get(controller);
                    sb.append("overlayManager=").append(omo).append("\n");
                    Field fe = omo.getClass().getDeclaredField("entries");
                    fe.setAccessible(true);
                    java.util.Map<?, ?> entries = (java.util.Map<?, ?>) fe.get(omo);
                    sb.append("entryKeys=").append(entries.keySet()).append("\n");
                    Object vwEntry = entries.get("enableVoiceWarn");
                    if (vwEntry != null) {
                        Field finst = vwEntry.getClass().getDeclaredField("instance");
                        finst.setAccessible(true);
                        Object vw = finst.get(vwEntry);
                        sb.append("voiceWarning=").append(vw).append("\n");
                        if (vw != null) {
                            Field fa = vw.getClass().getDeclaredField("alerts");
                            fa.setAccessible(true);
                            java.util.Map<?, ?> alerts = (java.util.Map<?, ?>) fa.get(vw);
                            long now = System.currentTimeMillis();
                            for (String k : new String[]{"warn_lowrpm", "warn_highrpm"}) {
                                Object alert = alerts.get(k);
                                if (alert != null) {
                                    dump(sb, alert, "isAct");
                                    dump(sb, alert, "lastTimePlay");
                                    dump(sb, alert, "coolDownMs");
                                    Field fl = alert.getClass().getDeclaredField("lastTimePlay");
                                    fl.setAccessible(true);
                                    long lp = fl.getLong(alert);
                                    sb.append(k).append(" sinceLastPlayMs=").append(now - lp).append("\n");
                                }
                            }
                            dump(sb, vw, "deathSilenced");
                        }
                    }
                } catch (Throwable t) {
                    sb.append("overlayManager read fail: ").append(t).append("\n");
                }
            }
        } catch (Throwable t) {
            sb.append("PROBE ERROR: ").append(t).append("\n");
            for (StackTraceElement e : t.getStackTrace()) sb.append("  at ").append(e).append("\n");
        }
        try {
            PrintWriter pw = new PrintWriter(new FileWriter(args, true));
            pw.print(sb.toString());
            pw.close();
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    private static void dump(StringBuilder sb, Object o, String name) throws Exception {
        if (o == null) {
            sb.append(name).append("=<null obj>\n");
            return;
        }
        Field f = null;
        Class<?> c = o.getClass();
        while (c != null && f == null) {
            try {
                f = c.getDeclaredField(name);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        if (f == null) {
            sb.append(name).append("=<no field>\n");
            return;
        }
        f.setAccessible(true);
        Object v = f.get(o);
        if (v != null && v.getClass().isArray()) {
            int len = java.lang.reflect.Array.getLength(v);
            StringBuilder a = new StringBuilder("[");
            for (int i = 0; i < len; i++) {
                if (i > 0) a.append(",");
                a.append(java.lang.reflect.Array.get(v, i));
            }
            sb.append(name).append("=").append(a).append("]\n");
        } else {
            sb.append(name).append("=").append(v).append("\n");
        }
    }
}
