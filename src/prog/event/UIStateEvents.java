package prog.event;

/**
 * Event type constants for UIStateBus.
 * Centralizes all UI State event identifiers for easy discovery and
 * refactoring.
 */
public final class UIStateEvents {

    private UIStateEvents() {
    }

    /**
     * Published when any configuration value is updated in memory.
     * Payload: String (the config key that changed)
     */
    public static final String CONFIG_CHANGED = "configChanged";

    /**
     * 当前飞机的 FM 换了（含缺失、损坏）。Payload: prog.fm.FMHandle。
     * 在识别机型的线程上派发，订阅方碰 Swing 必须自行 invokeLater。
     */
    public static final String FM_CHANGED = "fmChanged";

    /**
     * Published when the Main Form is fully initialized and visible.
     * Payload: None
     */
    public static final String UI_READY = "uiReady";

    /**
     * Payload for CONFIG_CHANGED event when a UI request to reset all configs is
     * made.
     */
    public static final String ACTION_RESET_REQUEST = "RESET_REQUEST";

    /**
     * Payload for CONFIG_CHANGED event when a global reset operation has finished.
     */
    public static final String ACTION_RESET_COMPLETED = "RESET_COMPLETED";

    /**
     * Published when the list of available voice packs has changed.
     * Payload: None
     */
    public static final String VOICE_PACKS_REFRESH = "voicePacksRefresh";

    /**
     * Published when the FM overlay toggle hotkey is pressed.
     * Payload: Integer (key code)
     */
    public static final String FM_OVERLAY_TOGGLE = "fmOverlayToggle";
}
