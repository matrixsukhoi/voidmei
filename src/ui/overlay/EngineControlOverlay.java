package ui.overlay;

import java.awt.Font;
import java.awt.Graphics2D;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import prog.Application;
import prog.frame.Frame;
import prog.frame.Var;
import prog.i18n.Lang;
import ui.base.CanvasOverlay;
import ui.component.LinearGauge;
import ui.component.StageGauge;

/** 引擎控制: 竖条在上排, 横条依次往下。没有对应数据的条不占位置。 */
public class EngineControlOverlay extends CanvasOverlay {
	private static final long serialVersionUID = 1L;

	private enum Bar {
		THROTTLE("disableEngineInfoThrottle", Var.THROTTLE, 110, true),
		PITCH("disableEngineInfoPitch", Var.RPM_THROTTLE, 100, true),
		POWER("disableEngineInfoPower", Var.POWER_PERCENT, 100, true),
		MIXTURE("disableEngineInfoMixture", Var.MIXTURE, 120, false),
		RADIATOR("disableEngineInfoRadiator", Var.RADIATOR, 100, false),
		COMPRESSOR("disableEngineInfoCompressor", Var.COMPRESSOR, 1, false),
		FUEL("disableEngineInfoLFuel", Var.FUEL_PERCENT, 100, false);

		final String disableKey;
		final Var source;
		final int max;
		final boolean vertical;

		Bar(String disableKey, Var source, int max, boolean vertical) {
			this.disableKey = disableKey;
			this.source = source;
			this.max = max;
			this.vertical = vertical;
		}

		/** 语言包在运行时才加载, 不能放进枚举常量 */
		String label() {
			switch (this) {
			case THROTTLE:
				return Lang.eThrottle;
			case PITCH:
				return Lang.eProppitch;
			case POWER:
				return Lang.ePowerPercent;
			case MIXTURE:
				return Lang.eMixture;
			case RADIATOR:
				return Lang.eRadiator;
			case COMPRESSOR:
				return Lang.eCompressor;
			default:
				return Lang.eFuelPer;
			}
		}

		/** 桨距、混合比、散热器、增压器: 喷气机和没有这些数据的机型不显示 */
		boolean shown(Frame f) {
			switch (this) {
			case PITCH:
			case MIXTURE:
			case RADIATOR:
			case COMPRESSOR:
				return !f.is(Var.JET) && f.has(source);
			default:
				return true;
			}
		}
	}

	private int fontSize;
	private Font font;
	private Font stageFont;
	/** 用户打开的条, 按枚举顺序 */
	private final Map<Bar, LinearGauge> gauges = new EnumMap<>(Bar.class);
	private final Set<Bar> shown = EnumSet.noneOf(Bar.class);

	public EngineControlOverlay() {
		super("引擎控制");
	}

	@Override
	public void reinitConfig() {
		fontSize = scaledFontSize();
		font = half("Sarasa Mono SC", Font.BOLD, fontSize);
		stageFont = half(settings.getFontName(), Font.BOLD, fontSize);
		gauges.clear();
		int rows = 0;
		for (Bar bar : Bar.values()) {
			if ("true".equals(config.getConfig(bar.disableKey)))
				continue;
			LinearGauge gauge = bar == Bar.COMPRESSOR ? new StageGauge(bar.label())
					: new LinearGauge(bar.label(), bar.max, bar.vertical);
			// 演示值: 条走到一半
			int half = bar.max / 2;
			gauge.update(half, String.valueOf(bar == Bar.COMPRESSOR ? half + 1 : half));
			gauges.put(bar, gauge);
			if (!bar.vertical)
				rows++;
		}
		shown.clear();
		shown.addAll(gauges.keySet());
		showEdge("engineInfoEdge");
		place(8 * fontSize, (13 * fontSize >> 1) + (rows + 1) * rowStep());
	}

	private int rowStep() {
		return fontSize + (fontSize >> 2);
	}

	@Override
	public void onFrame(Frame f) {
		boolean changed = false;
		for (Map.Entry<Bar, LinearGauge> e : gauges.entrySet()) {
			Bar bar = e.getKey();
			if (!bar.shown(f)) {
				changed |= shown.remove(bar);
				continue;
			}
			changed |= shown.add(bar);
			LinearGauge gauge = e.getValue();
			double value = f.get(bar.source, 0);
			if (bar == Bar.COMPRESSOR)
				changed |= ((StageGauge) gauge).update((int) value, f);
			else
				changed |= gauge.update((int) value,
						f.has(bar.source) ? String.valueOf(Math.round(value)) : "-");
		}
		if (changed)
			repaint();
	}

	@Override
	protected void draw(Graphics2D g) {
		int x = fontSize >> 1;
		int top = 3 * fontSize;
		int length = 4 * fontSize;
		int thickness = fontSize >> 1;
		int dx = 0;
		int dy = length + (fontSize >> 1);
		for (Bar bar : shown) {
			LinearGauge gauge = gauges.get(bar);
			if (bar.vertical) {
				gauge.draw(g, x + dx, top, length, thickness, font);
				dx += 5 * fontSize >> 1;
			} else {
				gauge.draw(g, x, top + dy, length, thickness, bar == Bar.COMPRESSOR ? stageFont : font);
				dy += rowStep();
			}
		}
	}
}
