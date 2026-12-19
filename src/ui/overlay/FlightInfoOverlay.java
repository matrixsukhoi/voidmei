package ui.overlay;

import java.util.List;

import ui.base.FieldOverlay;
import ui.model.FieldDefinition;
import ui.model.FlightInfoConfig;
import ui.renderer.BOSStyleRenderer;
import ui.renderer.OverlayRenderer;

/**
 * FlightInfo overlay window displaying real-time flight data.
 *
 * Extends FieldOverlay for event-driven updates.
 * Uses FlightInfoConfig for field definitions and BOSStyleRenderer for display.
 */
public class FlightInfoOverlay extends FieldOverlay {
	private static final long serialVersionUID = 6759127498151892589L;
	private static final String SPAWN_TIMER_FIELD = "getSpawnTimerSeconds";
	private static final int SPAWN_TIMER_TICK_MS = 200;

	private FlightInfoConfig flightInfoConfig;
	private ui.model.TelemetrySource service;
	private javax.swing.Timer spawnTimerTicker;
	private int lastSpawnTimerSeconds = Integer.MIN_VALUE;

	public FlightInfoOverlay() {
		super();
		setTitle("飞行信息");
	}

	@Override
	protected OverlayRenderer createRenderer() {
		return new BOSStyleRenderer();
	}

	@Override
	protected List<FieldDefinition> getFieldDefinitions() {
		if (flightInfoConfig == null)
			return null;
		return flightInfoConfig.getFieldDefinitions();
	}

	/**
	 * Standardized initialization.
	 */
	public void init(prog.Controller c, prog.Service s, prog.config.OverlaySettings settings) {
		this.service = s;
		// 使用 getConfigProvider() 获取配置接口，而不是直接使用 Controller
		prog.config.ConfigProvider configProvider = c.getConfigProvider();
		this.config = configProvider;
		this.flightInfoConfig = ui.model.FlightInfoConfig.createDefault(configProvider, settings.getGroupConfig());

		// Standardize style/font keys from Config object
		this.numFontKey = flightInfoConfig.numFontKey;
		this.labelFontKey = flightInfoConfig.labelFontKey;
		this.columnKey = flightInfoConfig.columnKey;
		this.edgeKey = flightInfoConfig.edgeKey;
		this.defaultShowEdge = flightInfoConfig.showEdge;
		this.title = flightInfoConfig.title;

		setOverlaySettings(settings);
		super.init(configProvider);

		if (s != null) {
			setVisible(true);
			startSpawnTimerTicker();
		}
	}

	public void onFlightData(prog.event.FlightDataEvent event) {
		super.onFlightData(event);
	}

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

	@Override
	public void reinitConfig() {
		if (overlaySettings != null) {
			// Refresh Config object from latest data
			this.flightInfoConfig = ui.model.FlightInfoConfig.createDefault(this.config,
					overlaySettings.getGroupConfig());

			// Sync style configuration
			this.numFontKey = flightInfoConfig.numFontKey;
			this.labelFontKey = flightInfoConfig.labelFontKey;
			this.columnKey = flightInfoConfig.columnKey;
			this.edgeKey = flightInfoConfig.edgeKey;
			this.defaultShowEdge = flightInfoConfig.showEdge;
			this.title = flightInfoConfig.title;
		}

		if (flightInfoConfig == null)
			return;

		super.reinitConfig();

		// Bind fields based on current telemetry source
		prog.config.ConfigLoader.GroupConfig groupConfig = flightInfoConfig.groupConfig;
		if (groupConfig != null && this.service != null) {
			bindDynamicFields(this.service, groupConfig.rows);
			repaint();
		}
		// 重建字段后立即刷新一次出生计时，避免无 FlightDataEvent 时停在预览演示值
		lastSpawnTimerSeconds = Integer.MIN_VALUE;
		refreshSpawnTimer();
	}

	/**
	 * 出生计时不需要等 FlightDataEvent：无效帧期间没有事件，纯事件驱动会让阵亡后
	 * 的显示停在旧值。EDT 定时器只重算这一个字段，显示秒数变化才重绘。
	 */
	private void startSpawnTimerTicker() {
		if (spawnTimerTicker == null) {
			spawnTimerTicker = new javax.swing.Timer(SPAWN_TIMER_TICK_MS, e -> refreshSpawnTimer());
			spawnTimerTicker.setRepeats(true);
		}
		spawnTimerTicker.start();
	}

	private void refreshSpawnTimer() {
		if (service == null) {
			return;
		}
		double seconds = service.getSpawnTimerSeconds();
		int whole = seconds < 0 ? -1 : (int) seconds;
		if (whole == lastSpawnTimerSeconds) {
			return;
		}
		lastSpawnTimerSeconds = whole;
		if (refreshBoundField(SPAWN_TIMER_FIELD) && panel != null) {
			panel.repaint();
		}
	}

	@Override
	public void dispose() {
		if (spawnTimerTicker != null) {
			spawnTimerTicker.stop();
			spawnTimerTicker = null;
		}
		super.dispose();
	}

	private void bindDynamicFields(ui.model.TelemetrySource s,
			java.util.List<prog.config.ConfigLoader.RowConfig> rows) {
		ui.model.FieldManager fm = this.fieldManager;
		for (prog.config.ConfigLoader.RowConfig row : rows) {
			if ("DATA".equals(row.type) && row.property != null && !row.property.isEmpty()) {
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

				fm.bind(row.property, valueSupplier, visibilitySupplier, row.precision, row.format);

				// 绑定 :na-when 表达式（条件性显示 "-"）
				if (row.naWhen != null) {
					ui.model.DataField df = fm.getField(row.property);
					if (df != null) {
						df.naWhenEvaluator = new ui.util.VisibilityExpressionEvaluator(row.naWhen, s);
					}
				}

				fm.setFieldVisible(row.property, row.getBool());
			}
			if (row.children != null && !row.children.isEmpty()) {
				bindDynamicFields(s, row.children);
			}
		}
	}

	// Manual loadPosition and saveCurrentPosition overrides removed.
	// DraggableOverlay handles this via OverlaySettings automatically.
}
