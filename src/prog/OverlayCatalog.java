package prog;

import prog.config.ConfigurationService;
import prog.config.HUDSettings;
import ui.base.FieldOverlay;
import ui.overlay.AttitudeOverlay;
import ui.overlay.ControlSurfacesOverlay;
import ui.overlay.CrosshairOverlay;
import ui.overlay.EngineControlOverlay;
import ui.overlay.FMUnpackedDataOverlay;
import ui.overlay.GearFlapsOverlay;
import ui.overlay.MiniHUDOverlay;
import ui.overlay.PowerInfoOverlay;

/** 全部 overlay 的清单: 开关键、所属配置分组、窗口, 以及改了哪些配置需要刷新预览 */
final class OverlayCatalog {
	static final String FM_DATA = "enableFMPrint";

	private OverlayCatalog() {
	}

	static void addAll(OverlayManager overlays, ConfigurationService config) {
		HUDSettings hud = config.getHUDSettings();
		overlays.add("enableEngineControl", config.getOverlaySettings("引擎控制"), EngineControlOverlay::new)
				.withInterest("disableEngineInfo", "fontSize");
		overlays.add("engineInfoSwitch", config.getOverlaySettings("动力信息"), PowerInfoOverlay::new)
				.withInterest("hudColumns", "perEngineThrust", "perEnginePower", "S.");
		// crosshairScale 是"minihud大小"的历史键名
		overlays.add("miniHUDSwitch", hud, () -> new MiniHUDOverlay(hud))
				.withInterest("crosshairScale", "miniHUD", "enableLayoutDebug", "miniHudLayout", "MonoNumFont");
		overlays.add("displayCrosshair", config.getOverlaySettings("准星"), CrosshairOverlay::new)
				.withInterest("crosshairName", "crosshairSize");
		overlays.add("flightInfoSwitch", config.getOverlaySettings("飞行信息"),
				() -> new FieldOverlay("飞行信息", "flightInfoFontC", "flightInfoFontC", "flightInfoColumn", "flightInfoEdge"))
				.withInterest("flightInfo", "disableFlightInfo");
		overlays.add("enableAxis", config.getOverlaySettings("舵面值"), ControlSurfacesOverlay::new);
		overlays.add("enableAttitudeIndicator", config.getOverlaySettings("地平仪"), AttitudeOverlay::new)
				.withInterest("attitudeIndicator");
		overlays.add("enablegearAndFlaps", config.getOverlaySettings("起落襟翼"), GearFlapsOverlay::new);
		overlays.add(FM_DATA, config.getOverlaySettings("FM拆包数据"), FMUnpackedDataOverlay::new)
				.withInterest("displayFmKey", "selectedFM", "fmInfoColumn", "show")
				.startsHidden();
	}
}
