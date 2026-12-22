package ui.overlay;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.alee.extended.layout.VerticalFlowLayout;
import com.alee.laf.label.WebLabel;
import com.alee.laf.panel.WebPanel;

import parser.Blkx;
import prog.Application;
import prog.fm.FMHandle;
import prog.frame.Frame;
import prog.i18n.Lang;
import ui.base.DraggableOverlay;

import static prog.util.PhysicsConstants.g;

/** FM 拆包数据: 逐行列出当前机型的飞行模型参数, 每一段可以单独开关。 */
public class FMUnpackedDataOverlay extends DraggableOverlay {
	private static final long serialVersionUID = 1L;
	private static final int ALPHA = 180;
	private static final Color HEADER = new Color(80, 60, 0, ALPHA);
	private static final Color[] STRIPES = { new Color(25, 25, 25, ALPHA), new Color(40, 40, 40, ALPHA) };
	private static final int FONT_SIZE = 14;
	/** 宽度以 1440 高的屏幕为准 */
	private static final double BASE_SCREEN_HEIGHT = 1440;

	private WebPanel list;
	private FMHandle fm = FMHandle.UNRESOLVED;

	public FMUnpackedDataOverlay() {
		super("FM拆包数据");
	}

	@Override
	protected void build() {
		list = new WebPanel(new VerticalFlowLayout(0, 0));
		list.setBackground(new Color(20, 20, 20, ALPHA));
		WebPanel root = new WebPanel(new BorderLayout());
		root.setWebColoredBackground(false);
		root.setBackground(new Color(0, 0, 0, 0));
		root.add(list, BorderLayout.CENTER);
		add(root);
	}

	@Override
	public void reinitConfig() {
		rebuild();
		setLocation(settings.getWindowX(getWidth()), settings.getWindowY(getHeight()));
	}

	@Override
	public void onFrame(Frame f) {
		show(f.fm);
	}

	@Override
	public void onPreview(FMHandle fm) {
		show(fm);
	}

	private void show(FMHandle current) {
		if (current == fm)
			return;
		fm = current;
		rebuild();
	}

	private void rebuild() {
		Font font = new Font(settings.getFontName(), Font.PLAIN, FONT_SIZE + settings.getFontSizeAdd());
		list.removeAll();
		int stripe = 0;
		for (String line : lines()) {
			boolean header = line.startsWith("FM文件") || line.startsWith("------fm器件");
			WebLabel label = new WebLabel(line);
			label.setFont(font);
			label.setForeground(Color.WHITE);
			label.setOpaque(true);
			label.setMargin(2, 6, 2, 6);
			label.setBackground(header ? HEADER : STRIPES[stripe++ % 2]);
			list.add(label);
		}
		double scale = Application.logicalHeight / BASE_SCREEN_HEIGHT * Application.dpiScale;
		int width = (int) Math.round(Application.defaultFontsize * 36 * scale);
		setSize(width, Math.min(list.getPreferredSize().height, Application.logicalHeight - 40));
		validate();
		repaint();
	}

	private List<String> lines() {
		Blkx b = fm.blkx;
		if (b == null)
			return Arrays.asList("FM Data Preview", "[No Data Loaded]");
		List<String> out = new ArrayList<>();
		add(out, Lang.bFmVersion, b.readFileName, b.version);
		if (on("showWeight"))
			add(out, Lang.bWeight, b.emptyweight, b.maxfuelweight);
		if (on("showCritSpeed"))
			add(out, Lang.bCritSpeed, b.CriticalSpeed * 3.6, b.vne);
		if (on("showGLoadLimits") && b.rawWingCritOverload != null)
			add(out, Lang.bAllowLoadFactor, minLoad(b, b.grossweight), maxLoad(b, b.grossweight),
					minLoad(b, b.halfweight), maxLoad(b, b.halfweight));
		if (on("showFlapLimits") && b.FlapsDestructionIndSpeed != null)
			for (int i = 0; i < b.FlapsDestructionNum; i++)
				add(out, Lang.bFlapRestrict, i, b.FlapsDestructionIndSpeed[i][0] * 100,
						b.FlapsDestructionIndSpeed[i][1]);
		if (on("showControlEffectiveness"))
			add(out, Lang.bEffSpeedAndPowerLoss, b.elavEff, b.aileronEff, b.rudderEff, b.elavPowerLoss,
					b.aileronPowerLoss, b.rudderPowerLoss);
		if (on("showNitro") && b.nitro > 0)
			add(out, Lang.bNitro, b.nitro, b.nitro / (b.nitroDecr * 60));
		if (on("showHeatRecovery"))
			add(out, Lang.bAverageHeatRecovery, b.avgEngRecoveryRate);
		if (on("showMaxLiftLoad"))
			add(out, Lang.bMaxLiftLoad350, (b.NoFlapWLL + 1) / 2, (b.FullFlapWLL + 1) / 2);
		if (on("showInertia") && b.MomentOfInertia != null && b.MomentOfInertia.length >= 3)
			add(out, Lang.bInertia, b.MomentOfInertia[2], b.MomentOfInertia[0], b.MomentOfInertia[1]);
		if (on("showLift"))
			add(out, Lang.bLift, b.AWing, b.AFuselage, b.NoFlapWLL, b.FullFlapWLL, b.OswaldsEfficiencyNumber,
					b.AspectRatio, b.SweptWingAngle);
		if (on("showDrag"))
			add(out, Lang.bDrag, b.CdS, b.CdS / (b.halfweight / 1000.0), b.indCdF, b.halfweight * b.indCdF,
					b.RadiatorCd, b.OilRadiatorCd);
		addPart(out, "showNoFlapsWing", b.NoFlapsWing);
		addPart(out, "showFullFlapsWing", b.FullFlapsWing);
		addPart(out, "showFuselage", b.Fuselage);
		addPart(out, "showFin", b.Fin);
		addPart(out, "showStab", b.Stab);
		return out;
	}

	private static double minLoad(Blkx b, double weight) {
		return 1.2 * (2 * b.rawWingCritOverload[0] / (g * weight) + 1);
	}

	private static double maxLoad(Blkx b, double weight) {
		return 1.2 * (2 * b.rawWingCritOverload[1] / (g * weight) - 1);
	}

	private void addPart(List<String> out, String configKey, Blkx.fm_parts part) {
		if (part == null || !on(configKey))
			return;
		add(out, Lang.bFmParts, part.name);
		add(out, Lang.bCdMin, part.CdMin);
		add(out, Lang.bCl0, part.Cl0);
		add(out, Lang.bAoACrit, part.AoACritLow, part.AoACritHigh);
		add(out, Lang.bAoACritCl, part.ClCritLow, part.ClCritHigh);
	}

	/** 语言包里的格式串可能含多行 */
	private static void add(List<String> out, String format, Object... args) {
		for (String line : String.format(format, args).split("\n"))
			if (!line.trim().isEmpty())
				out.add(line.trim());
	}

	/** 没配置过的按打开处理 */
	private boolean on(String configKey) {
		String value = config.getConfig(configKey);
		return value == null || value.isEmpty() || Boolean.parseBoolean(value);
	}
}
