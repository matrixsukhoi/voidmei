package ui.minihud;

import java.util.Arrays;

import parser.Airfield;
import prog.frame.Frame;
import prog.frame.Phase;
import prog.frame.Var;

/** 预览时喂给条和仪表的演示数据。文本组件用自己的演示文字, 不看这里。 */
public final class MiniHudPreviewData {
	public static final Frame FRAME = create();

	private MiniHudPreviewData() {
	}

	private static Frame create() {
		Frame.Builder b = new Frame.Builder();
		b.phase = Phase.FLYING;
		b.mapGrid = "C4";
		// 一友一敌, 跑道都够长
		b.airfields = Arrays.asList(new Airfield(11400, 3200, true, 250, "C4"),
				new Airfield(12400, 1670, false, 355, "F9"));
		b.put(Var.COMPASS, 270).put(Var.HORIZON_PITCH, -5).put(Var.HORIZON_ROLL, -10).put(Var.AOS, 1);
		b.put(Var.THROTTLE, 100).put(Var.FUEL_FRACTION, 0.2).put(Var.AOA_MARGIN, 0.2);
		b.put(Var.HAS_FLAPS, true).put(Var.FLAPS, 20).put(Var.FLAPS_LIMIT, 100);
		b.put(Var.SPEED_RATIO, 0.6).put(Var.STALL_RATIO, 0.25).put(Var.UNIT_MACH_RATIO, 0.9);
		b.put(Var.AILERON_LOCK_RATIO, 0.7).put(Var.RUDDER_LOCK_RATIO, 0.75);
		return b.build();
	}
}
