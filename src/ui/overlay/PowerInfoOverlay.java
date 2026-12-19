package ui.overlay;

import java.util.ArrayList;
import java.util.List;

import prog.event.FlightDataEvent;
import ui.base.FieldOverlay;
import ui.layout.renderer.RowRendererRegistry;
import ui.model.FieldDefinition;
import ui.model.EngineInfoConfig;
import ui.renderer.BOSStyleRenderer;
import ui.renderer.OverlayRenderer;

/**
 * EngineInfo overlay window displaying real-time engine data.
 *
 * Refactored to extend FieldOverlay for consistent event-driven updates.
 * Uses EngineInfoConfig for configuration and field definitions.
 */
public class PowerInfoOverlay extends FieldOverlay {
	/** 推力分台显示开关（动力信息 → 显示设置） */
	private static final String PER_ENGINE_KEY = "perEngineThrust";
	private RowRendererRegistry registry;
	private static final long serialVersionUID = 1L;

	private EngineInfoConfig engineInfoConfig;
	private ui.model.TelemetrySource service;
	/** 当前逐台行是按几台发动机构建的（-1 = 还没构建过） */
	private int builtEngineCount = -1;
	/** 推力分台显示开关的快照（reinitConfig 时刷新，避免每帧读配置） */
	private boolean perEngineMode = false;

	public PowerInfoOverlay() {
		super();
		this.registry = new RowRendererRegistry();
		setTitle("动力信息");
	}

	@Override
	protected OverlayRenderer createRenderer() {
		return new BOSStyleRenderer();
	}

	/**
	 * 推力分台显示：合计推力行原地换成「推力1..N」，位置保持在功率下面；
	 * 功率等其它字段不动。台数 = 8111 实报（预览态用 2 台演示）。
	 */
	@Override
	protected List<FieldDefinition> getFieldDefinitions() {
		if (engineInfoConfig == null)
			return null;
		List<FieldDefinition> base = engineInfoConfig.getFieldDefinitions();
		if (!isPerEngineActive())
			return base;
		int n = perEngineRowCount();
		List<FieldDefinition> defs = new ArrayList<>(base.size() + n);
		for (FieldDefinition def : base) {
			if ("getThrust".equals(def.key)) {
				for (int i = 1; i <= n; i++)
					defs.add(new FieldDefinition(engineThrustKey(i), "推力" + i, "Kgf", null, false, false, "500"));
			} else {
				defs.add(def);
			}
		}
		return defs;
	}

	/** 推力分台显示开关是否开启（快照，reinitConfig 时刷新） */
	private boolean isPerEngineMode() {
		return perEngineMode;
	}

	/** 按台显示的行数：游戏实报台数；预览态没有 Service，用 2 台演示 */
	private int perEngineRowCount() {
		return service != null ? service.getEngineCount() : 2;
	}

	/** 单发机型不拆台（和合计等价，保持原标签） */
	private boolean isPerEngineActive() {
		return isPerEngineMode() && perEngineRowCount() >= 2;
	}

	private static String engineThrustKey(int engineNo) {
		return "engineThrust" + engineNo;
	}

	/**
	 * Standardized initialization.
	 */
	public void init(prog.Controller c, prog.Service s, prog.config.OverlaySettings settings) {
		this.service = s; // Assign service FIRST so reinitConfig can use it
		// 使用 getConfigProvider() 获取配置接口，而不是直接使用 Controller
		prog.config.ConfigProvider configProvider = c.getConfigProvider();
		this.config = configProvider;
		this.engineInfoConfig = ui.model.EngineInfoConfig.createDefault(configProvider, settings.getGroupConfig());

		// Standardize style/font keys from Config object
		this.numFontKey = engineInfoConfig.numFontKey;
		this.labelFontKey = engineInfoConfig.labelFontKey;
		this.fontAddKey = engineInfoConfig.fontAddKey;
		this.columnKey = engineInfoConfig.columnKey;
		this.edgeKey = engineInfoConfig.edgeKey;
		this.defaultShowEdge = engineInfoConfig.showEdge;
		this.title = engineInfoConfig.title;

		setOverlaySettings(settings);
		super.init(configProvider);

		if (s != null) {
			setVisible(true);
		}
	}

	// Note: Manifold pressure unit/precision switching is now handled by FieldOverlay
	// via unitSupplier/precisionSupplier bound from :unit-source/:precision-source in config

	/**
	 * Initialize for preview mode using standardized signature.
	 */
	public void initPreview(prog.Controller c, prog.config.OverlaySettings settings) {
		this.isPreview = true;  // Set BEFORE init() to prevent FlightDataBus subscription
		init(c, null, settings);
		applyPreviewStyle();
		setupDragListeners();
		setVisible(true);
		reinitConfig();  // Required: refreshes preview layout/styling
	}

	/**
	 * Custom reinitConfig to handle specific EngineInfo visibility logic.
	 */
	@Override
	public void reinitConfig() {
		// 先刷新开关快照：下面 super.reinitConfig() 会经 getFieldDefinitions() 建字段
		this.perEngineMode = config != null && "true".equals(config.getConfig(PER_ENGINE_KEY));
		if (overlaySettings != null) {
			// Refresh Config object from latest data
			this.engineInfoConfig = ui.model.EngineInfoConfig.createDefault(this.config,
					overlaySettings.getGroupConfig());

			// Sync style configuration
			this.numFontKey = engineInfoConfig.numFontKey;
			this.labelFontKey = engineInfoConfig.labelFontKey;
			this.fontAddKey = engineInfoConfig.fontAddKey;
			this.columnKey = engineInfoConfig.columnKey;
			this.edgeKey = engineInfoConfig.edgeKey;
			this.defaultShowEdge = engineInfoConfig.showEdge;
			this.title = engineInfoConfig.title;
		}

		if (engineInfoConfig == null)
			return;

		// 1. Standard FieldOverlay reinit (Fonts, Layout, Window Size)
		super.reinitConfig();

		// 2. Bind the fields to data sources
		prog.config.ConfigLoader.GroupConfig groupConfig = engineInfoConfig.groupConfig;
		if (groupConfig != null && service != null) {
			bindDynamicFields(service, groupConfig.rows);
			bindPerEngineFields(service);
			repaint();
		}
		builtEngineCount = perEngineRowCount();
	}

	/**
	 * 飞行中台数变化（首次拿到数据/换机型/退局）后按新台数重建字段与窗口高度。
	 * 只在台数真的变了时重建，避免每帧动布局。
	 */
	@Override
	public void onFlightData(FlightDataEvent event) {
		super.onFlightData(event);
		if (isPerEngineMode() && service != null && service.getEngineCount() != builtEngineCount) {
			builtEngineCount = service.getEngineCount();
			javax.swing.SwingUtilities.invokeLater(() -> {
				// 重建可能排在 dispose 之后，已销毁就不再动布局
				if (isDisplayable())
					reinitConfig();
			});
		}
	}

	/** 逐台推力绑定：台数不足由定义阶段过滤，这里只绑存在的台 */
	private void bindPerEngineFields(ui.model.TelemetrySource s) {
		int n = s.getEngineCount();
		for (int i = 1; i <= n; i++) {
			final int index = i - 1;
			fieldManager.bind(engineThrustKey(i), () -> s.getEngineThrust(index), null, 0, null);
		}
	}

	// Manual loadPosition and saveCurrentPosition overrides removed.

	/**
	 * Dynamically binds fields based on ConfigLoader.RowConfig items.
	 * 支持 :visible-when 表达式进行精细的可见性控制
	 */
	private void bindDynamicFields(ui.model.TelemetrySource s,
			java.util.List<prog.config.ConfigLoader.RowConfig> rows) {
		ui.model.FieldManager fm = this.fieldManager;

		for (prog.config.ConfigLoader.RowConfig row : rows) {
			// Bind if it's a DATA Item (and has a target)
			if ("DATA".equals(row.type) && row.property != null && !row.property.isEmpty()) {
				// Use ReflectBinder to create a zero-GC supplier
				java.util.function.DoubleSupplier valueSupplier = ui.util.ReflectBinder.resolveDouble(s, row.property);

				// 构建 visibilitySupplier
				// 仅使用 :visible-when 表达式控制可见性，移除自动推断 isXXXValid 机制
				// 原因：自动推断会导致意外的字段隐藏（如转半径 > 9999m 时被隐藏）
				java.util.function.BooleanSupplier visibilitySupplier = null;

				if (row.visibleWhen != null) {
					// 使用表达式求值器（visibleWhen 是预解析的 SExp 对象）
					final ui.util.VisibilityExpressionEvaluator evaluator =
						new ui.util.VisibilityExpressionEvaluator(row.visibleWhen, s);
					final java.util.function.DoubleSupplier vs = valueSupplier;
					visibilitySupplier = () -> evaluator.evaluate(vs.getAsDouble());
				}
				// 没有 :visible-when 的字段默认始终可见

				// Resolve dynamic unit source if specified
				java.util.function.Supplier<String> unitSupplier = null;
				if (row.unitSource != null && !row.unitSource.isEmpty()) {
					unitSupplier = ui.util.ReflectBinder.resolveString(s, row.unitSource);
				}

				// Resolve dynamic precision source if specified
				java.util.function.IntSupplier precisionSupplier = null;
				if (row.precisionSource != null && !row.precisionSource.isEmpty()) {
					precisionSupplier = ui.util.ReflectBinder.resolveInt(s, row.precisionSource);
				}

				// Use extended bind if we have dynamic suppliers, otherwise use standard bind
				if (unitSupplier != null || precisionSupplier != null) {
					fm.bind(row.property, valueSupplier, visibilitySupplier, row.precision, row.format,
							unitSupplier, precisionSupplier);
				} else {
					fm.bind(row.property, valueSupplier, visibilitySupplier, row.precision, row.format);
				}

				// 绑定 :na-when 表达式（条件性显示 "-"）
				if (row.naWhen != null) {
					ui.model.DataField df = fm.getField(row.property);
					if (df != null) {
						df.naWhenEvaluator = new ui.util.VisibilityExpressionEvaluator(row.naWhen, s);
					}
				}

				// Apply visibility immediately based on config value
				fm.setFieldVisible(row.property, row.getBool());
			}

			// Recurse for groups
			if (row.children != null && !row.children.isEmpty()) {
				bindDynamicFields(s, row.children);
			}
		}
	}
}
