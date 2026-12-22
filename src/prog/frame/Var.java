package prog.frame;

import java.util.HashMap;
import java.util.Map;

/**
 * 每轮产出的全部命名变量, 面板、告警、记录和 cfg 都按这张表取数。缺失一律是 NaN, 开关量是 0/1。
 * 第二个名字是 cfg 沿用多年的写法 (getIAS), 用户手里的配置靠它继续有效, 不能删。
 */
public enum Var {
	// 速度
	IAS("ias", "getIAS"),
	TAS("tas", "getTAS"),
	/** 按表速和高度推算, 比 8111 的两位小数更细 */
	MACH("mach", "getMach"),
	/** 8111 原值, 飞行记录用 */
	MACH_RAW("machRaw"),
	ACCELERATION("acceleration", "getAcceleration"),
	/** 单位剩余功率 (m/s) */
	SEP("sep", "getSEP"),
	/** 单位能量 (J/kg) 与能量高度 (m) */
	ENERGY("energy", "getEnergyJKg"),
	ENERGY_HEIGHT("energyHeight"),

	// 高度
	ALTITUDE("altitude", "getAltitude"),
	/** 没有无线电高度表的机型缺失 */
	RADIO_ALTITUDE("radioAltitude", "getRadioAltitude"),
	/** 座舱仪表原值, 单位随机型, 飞行记录用 */
	RADIO_ALTITUDE_RAW("radioAltitudeRaw"),
	RADIO_ALTITUDE_RATE("radioAltitudeRate"),
	/** 离地不足 500 米 */
	NEAR_GROUND("nearGround"),
	/** 仪表爬升率, 没有仪表时取 8111 的 Vy */
	CLIMB("climb", "getVario"),
	CLIMB_RAW("climbRaw"),

	// 姿态与机动
	COMPASS("compass", "getCompass"),
	HORIZON_PITCH("horizonPitch", "getAviahorizonPitch"),
	HORIZON_ROLL("horizonRoll", "getAviahorizonRoll"),
	AOA("aoa", "getAoA"),
	AOS("aos", "getAoS"),
	/** 8111 的法向过载 */
	NY("ny"),
	/** 扣除重力分量后的转弯过载 */
	TURN_LOAD("turnLoad", "getNy"),
	TURN_RATE("turnRate", "getTurnRate"),
	TURN_RADIUS("turnRadius", "getTurnRadius"),
	ROLL_RATE("rollRate", "getRollRate"),
	ROLL_RATE_RAW("rollRateRaw"),

	// 操纵面
	AILERON("aileron", "getAileron"),
	ELEVATOR("elevator", "getElevator"),
	RUDDER("rudder", "getRudder"),
	TRIMMER("trimmer"),
	FLAPS("flaps", "getFlaps"),
	FLAPS_EXTENDING("flapsExtending"),
	/** 当前表速下襟翼最多能放到多少 */
	FLAPS_LIMIT("flapsLimit"),
	GEAR("gear", "getGear"),
	AIRBRAKE("airbrake", "getAirbrake"),
	WING_SWEEP("wingSweep", "getWingSweep"),
	/** 起落架或减速板正在动作 */
	CONFIG_MOVING("configMoving"),

	// 动力 (推力、功率为全机合计, 其余只有 1 号机)
	THROTTLE("throttle", "getThrottle"),
	RPM("rpm", "getRPM"),
	MAX_RPM("maxRpm"),
	RPM_THROTTLE("rpmThrottle", "getRPMThrottle"),
	PROP_PITCH("propPitch", "getPitch"),
	PROP_EFFICIENCY("propEfficiency", "getPropEfficiency"),
	MIXTURE("mixture", "getUnknownMixture"),
	RADIATOR("radiator", "getRadiator"),
	COMPRESSOR("compressor", "getCompressorStage"),
	/** 从 0 起; 单级增压或无 FM 时缺失 */
	COMPRESSOR_OPTIMAL("compressorOptimal"),
	COMPRESSOR_MISMATCH("compressorMismatch"),
	MANIFOLD("manifold", "getManifoldPressure"),
	MANIFOLD_PSI("manifoldPsi", "getManifoldPressurePounds"),
	MANIFOLD_INHG("manifoldInHg", "getManifoldPressureInchHg"),
	/** 跟随座舱单位制的进气压 */
	MANIFOLD_LOCAL("manifoldLocal", "getManifoldPressureDisplay"),
	MANIFOLD_LOCAL_PRECISION("manifoldLocalPrecision", "getManifoldPressureDisplayPrecision"),
	THRUST("thrust", "getThrust"),
	POWER("power", "getHorsePower"),
	EFFECTIVE_POWER("effectivePower", "getEffHp"),
	/** 占峰值的百分比, 可超过 100 */
	OUTPUT_PERCENT("outputPercent"),
	POWER_PERCENT("powerPercent", "getPowerPercent"),
	ENGINE_RESPONSE("engineResponse", "getEngineResponse"),
	WATER_TEMP("waterTemp", "getWaterTemp"),
	OIL_TEMP("oilTemp", "getOilTemp"),
	HEAT_SECONDS("heatSeconds", "getHeatTolerance"),
	FUEL_PRESSURE("fuelPressure"),
	ENGINE_COUNT("engineCount", "getEngineCount"),
	/** 分台数据, 按发动机编号取, 如 engineThrust[2] */
	ENGINE_THRUST("engineThrust"),
	ENGINE_POWER("enginePower"),

	// 油料与重量
	FUEL("fuel", "getMassFuel"),
	FUEL_RAW("fuelRaw"),
	FUEL_PERCENT("fuelPercent", "getFuelPercent"),
	FUEL_MILLIS("fuelMillis", "getFuelTimeMili"),
	WEP("wep", "getWepKg"),
	WEP_SECONDS("wepSeconds", "getWepTime"),
	BOOSTER("booster", "getBoosterFuelKg"),
	BOOSTER_PERCENT("boosterPercent", "getBoosterFuelPercent"),
	WEIGHT("weight", "getTotalWeight"),
	/** 燃油占全重的比例 */
	FUEL_FRACTION("fuelFraction"),

	// 极限
	IAS_LIMIT("iasLimit"),
	MACH_LIMIT("machLimit"),
	/** 接近速度极限, 或减速板全开 */
	OVERSPEED("overspeed"),
	SPEED_RATIO("speedRatio", "getSpeedLimitRatio"),
	STALL_RATIO("stallRatio"),
	AILERON_LOCK_RATIO("aileronLockRatio", "getAileronLockRatio"),
	RUDDER_LOCK_RATIO("rudderLockRatio", "getRudderLockRatio"),
	UNIT_MACH_RATIO("unitMachRatio", "getUnitMachLimitRatio"),
	STALL_SPEED("stallSpeed", "getStallSpeed"),
	/** 临界攻角; 直升机和无 FM 时缺失 */
	AOA_LIMIT("aoaLimit"),
	/** 剩余攻角占临界攻角的比例 */
	AOA_MARGIN("aoaMargin"),

	// 位置与时间
	MAP_X("mapX"),
	MAP_Y("mapY"),
	SPAWN_SECONDS("spawnSeconds", "getSpawnTimerSeconds"),

	// 机型特征
	ENGINE_KNOWN("engineKnown", "isEngineCheckDone"),
	JET("jet", "isJetEngine"),
	PROP("prop", "isPropEngine"),
	PISTON("piston", "isPistonEngine"),
	TURBOPROP("turboprop", "isTurbopropEngine"),
	HELICOPTER("helicopter"),
	HAS_WEP("hasWep", "hasWep"),
	HAS_BOOSTER("hasBooster", "hasBooster"),
	/** 无 FM 时按有襟翼处理 */
	HAS_FLAPS("hasFlaps"),
	IMPERIAL("imperial", "isImperial");

	private static final Map<String, Var> BY_NAME = new HashMap<>();
	static {
		for (Var v : values()) {
			BY_NAME.put(v.id, v);
			if (v.cfgName != null)
				BY_NAME.put(v.cfgName, v);
		}
	}

	public final String id;
	private final String cfgName;

	Var(String id) {
		this(id, null);
	}

	Var(String id, String cfgName) {
		this.id = id;
		this.cfgName = cfgName;
	}

	/** 按新名字或 cfg 旧名字查找, 没有返回 null。 */
	public static Var find(String name) {
		return BY_NAME.get(name);
	}

	/** 分台变量: 必须带发动机编号 */
	boolean perEngine() {
		return this == ENGINE_THRUST || this == ENGINE_POWER;
	}
}
