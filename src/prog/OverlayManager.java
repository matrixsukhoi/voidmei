package prog;

import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import ui.base.DraggableOverlay;
import ui.util.NativeWindowStyle;

/**
 * Manages overlay lifecycle: creation, initialization, and disposal.
 * Uses ActivationStrategy for flexible activation conditions.
 */
public class OverlayManager {

    private final Controller tc;
    private final Map<String, OverlayEntry<?>> entries = new LinkedHashMap<>();

    public OverlayManager(Controller tc) {
        this.tc = tc;
    }

    /**
     * Register an overlay with a config-based activation strategy.
     */
    /**
     * Register an overlay with a config-based activation strategy.
     */
    public <T> OverlayManager register(String configKey,
            Supplier<T> factory,
            Consumer<T> initializer,
            boolean needsThread) {
        entries.put(configKey, new OverlayEntry<>(
                configKey,
                factory,
                initializer,
                null,
                null,
                needsThread,
                ActivationStrategy.config(configKey)));
        return this;
    }

    /**
     * Register an overlay with preview support using config-based activation.
     */
    public <T> OverlayManager registerWithPreview(String configKey,
            Supplier<T> factory,
            Consumer<T> gameModeInitializer,
            Consumer<T> previewInitializer,
            Consumer<T> reinitializer,
            boolean needsThread) {
        entries.put(configKey, new OverlayEntry<>(
                configKey,
                factory,
                gameModeInitializer,
                previewInitializer,
                reinitializer,
                needsThread,
                ActivationStrategy.config(configKey)));
        return this;
    }

    /**
     * Register an overlay with a custom activation strategy.
     */
    public <T> OverlayManager registerWithStrategy(String key,
            Supplier<T> factory,
            Consumer<T> gameModeInitializer,
            Consumer<T> previewInitializer,
            Consumer<T> reinitializer,
            boolean needsThread,
            ActivationStrategy strategy) {
        entries.put(key, new OverlayEntry<>(
                key,
                factory,
                gameModeInitializer,
                previewInitializer,
                reinitializer,
                needsThread,
                strategy));
        return this;
    }

    /**
     * Open all registered overlays for game mode.
     */
    public void openAll() {
        OverlayContext ctx = OverlayContext.forGameMode(tc);
        for (OverlayEntry<?> entry : entries.values()) {
            if (entry.shouldActivate(ctx)) {
                entry.open(ctx);
            }
        }
    }

    /**
     * Close all active overlays.
     */
    public void closeAll() {
        for (OverlayEntry<?> entry : entries.values()) {
            entry.close();
        }
    }

    /**
     * Refresh all overlays for preview mode.
     * Includes defense-in-depth check to prevent stale callbacks from creating overlays.
     */
    public void refreshAllPreviews() {
        // Defense-in-depth: verify still in preview mode
        // 修复: 双守卫——游戏模式运行态 State 也是 PREVIEW（一词二义），仅判 State
        // 拦不住游戏模式误入，preview 上下文会 close 掉 gameModeOnly overlay
        //（如 VoiceWarning，被关后全部语音告警静默且无人重启）
        if (!tc.isSettingsPreviewActive() || tc.State != ControllerState.PREVIEW) {
            prog.util.Logger.info("OverlayManager",
                "Skipping refreshAllPreviews: not in settings preview mode (state=" + tc.State + ")");
            return;
        }
        OverlayContext ctx = OverlayContext.forPreviewMode(tc);
        for (OverlayEntry<?> entry : entries.values()) {
            entry.refreshPreview(ctx);
        }
    }

    /**
     * Re-initialize all active overlays (Game Mode).
     */
    public void reinitActiveOverlays() {
        for (OverlayEntry<?> entry : entries.values()) {
            reinitEntry(entry);
        }
    }

    private <T> void reinitEntry(OverlayEntry<T> entry) {
        if (entry.instance != null && entry.reinitializer != null) {
            // prog.util.Logger.info("OverlayManager", "Re-initializing active overlay: " +
            // entry.key);
            entry.reinitializer.accept(entry.instance);
        }
    }

    /**
     * 游戏态 overlay 统一鼠标穿透，让点击落到下面的游戏窗口。
     *
     * <p>只对游戏态调用：预览态窗口要保持拖拽与控件交互。BaseOverlay 的 run 循环
     * 是异步 setVisible，首次显示用 componentShown 兜底；扩展样式跟随 HWND 保留，
     * 失焦隐藏/恢复不需要重设。
     */
    private static void applyClickThroughForGameMode(Object overlay) {
        if (!(overlay instanceof Window))
            return;
        final Window window = (Window) overlay;
        window.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentShown(ComponentEvent e) {
                NativeWindowStyle.setClickThrough(window, true);
            }
        });
        NativeWindowStyle.setClickThrough(window, true);
    }

    /**
     * Get all active overlays.
     */
    public List<Object> getActiveOverlays() {
        List<Object> result = new ArrayList<>();
        for (OverlayEntry<?> entry : entries.values()) {
            if (entry.instance != null) {
                result.add(entry.instance);
            }
        }
        return result;
    }

    /**
     * Get a specific overlay by key.
     */
    @SuppressWarnings("unchecked")
    public <T> T get(String key) {
        OverlayEntry<?> entry = entries.get(key);
        return entry != null ? (T) entry.instance : null;
    }

    /**
     * Check if an overlay is active.
     */
    public boolean isActive(String key) {
        OverlayEntry<?> entry = entries.get(key);
        return entry != null && entry.instance != null;
    }

    /**
     * Temporarily suspend alwaysOnTop for all active overlays.
     * Call before showing modal dialogs to ensure dialogs are interactive.
     *
     * @deprecated Use {@link AlwaysOnTopCoordinator#dialogWillShow()} instead.
     *             This method is kept for backward compatibility.
     */
    @Deprecated
    public synchronized void suspendAlwaysOnTop() {
        AlwaysOnTopCoordinator.getInstance().dialogWillShow();
    }

    /**
     * Restore alwaysOnTop for all active overlays.
     * Call after modal dialogs are dismissed.
     *
     * @deprecated Use {@link AlwaysOnTopCoordinator#dialogDidDismiss()} instead.
     *             This method is kept for backward compatibility.
     */
    @Deprecated
    public synchronized void restoreAlwaysOnTop() {
        AlwaysOnTopCoordinator.getInstance().dialogDidDismiss();
    }

    /**
     * Refresh overlays that are interested in the changed config key.
     */
    public void refreshPreviews(String changedKey) {
        // 修复: 与 refreshAllPreviews 同款守卫——游戏模式误入时 preview 上下文会
        // close 掉 gameModeOnly overlay（VoiceWarning 等），非设置预览直接拒绝
        if (!tc.isSettingsPreviewActive()) {
            prog.util.Logger.info("OverlayManager",
                "Skipping refreshPreviews(" + changedKey + "): not in settings preview mode");
            return;
        }
        OverlayContext ctx = OverlayContext.forPreviewMode(tc);
        boolean isGlobal = isGlobalConfig(changedKey);

        for (OverlayEntry<?> entry : entries.values()) {
            if (isGlobal || entry.isInterestedIn(changedKey)) {
                entry.refreshPreview(ctx);
            }
        }
    }

    /**
     * Config keys that affect all overlays and trigger global refresh.
     */
    private static final Set<String> GLOBAL_CONFIG_KEYS = new HashSet<>(Arrays.asList(
        "AAEnable",
        "simpleFont",
        "Interval",
        "voiceVolume",
        "ui_layout.cfg"
    ));

    /**
     * Config key prefixes that affect all overlays.
     */
    private static final String[] GLOBAL_CONFIG_PREFIXES = {
        "Global",
        "font"
    };

    private boolean isGlobalConfig(String key) {
        if (key == null) return true;

        if (GLOBAL_CONFIG_KEYS.contains(key)) return true;

        for (String prefix : GLOBAL_CONFIG_PREFIXES) {
            if (key.startsWith(prefix)) return true;
        }

        return false;
    }

    /**
     * Internal class to hold overlay registration info and State.
     */
    private static class OverlayEntry<T> {
        final String key;
        final Supplier<T> factory;
        final Consumer<T> gameModeInitializer;
        final Consumer<T> previewInitializer;
        final Consumer<T> reinitializer;
        final boolean needsThread;
        final ActivationStrategy strategy;
        final List<String> interestedPrefixes = new ArrayList<>();

        T instance;
        Thread thread;

        OverlayEntry(String key, Supplier<T> factory,
                Consumer<T> gameModeInitializer, Consumer<T> previewInitializer,
                Consumer<T> reinitializer, boolean needsThread,
                ActivationStrategy strategy) {
            this.key = key;
            this.factory = factory;
            this.gameModeInitializer = gameModeInitializer;
            this.previewInitializer = previewInitializer;
            this.reinitializer = reinitializer;
            this.needsThread = needsThread;
            this.strategy = strategy;

            // Default interest: own key
            this.interestedPrefixes.add(key);
        }

        void addInterest(String prefix) {
            this.interestedPrefixes.add(prefix);
        }

        boolean isInterestedIn(String changedKey) {
            if (changedKey == null || changedKey.equals(key))
                return true;
            for (String prefix : interestedPrefixes) {
                if (changedKey.startsWith(prefix))
                    return true;
            }
            return false;
        }

        boolean shouldActivate(OverlayContext ctx) {
            return strategy.shouldActivate(ctx);
        }

        synchronized void open(OverlayContext ctx) {
            if (instance != null) {
                prog.util.Logger.info("OverlayManager",
                        "Skipping open for " + key + ": already active instance=" + instance);
                return;
            }

            prog.util.Logger.info("OverlayManager", "Opening overlay: " + key);
            instance = factory.get();
            if (gameModeInitializer != null) {
                gameModeInitializer.accept(instance);
            }
            applyClickThroughForGameMode(instance);

            if (needsThread && instance instanceof Runnable) {
                thread = new Thread((Runnable) instance);
                thread.start();
                prog.util.Logger.info("OverlayManager", "Started thread for: " + key);
            }
        }

        synchronized void refreshPreview(OverlayContext ctx) {
            boolean shouldBeOpen = shouldActivate(ctx);

            if (shouldBeOpen) {
                if (instance == null) {
                    prog.util.Logger.info("OverlayManager", "Creating preview overlay: " + key);
                    instance = factory.get();
                    if (previewInitializer != null) {
                        previewInitializer.accept(instance);
                    } else if (gameModeInitializer != null) {
                        gameModeInitializer.accept(instance);
                    }

                    if (needsThread && instance instanceof Runnable) {
                        thread = new Thread((Runnable) instance);
                        thread.start();
                        prog.util.Logger.info("OverlayManager", "Started thread for preview: " + key);
                    }
                } else if (reinitializer != null) {
                    // prog.util.Logger.info("OverlayManager", "Re-initializing existing preview: "
                    // + key);
                    reinitializer.accept(instance);
                }
            } else if (instance != null) {
                prog.util.Logger.info("OverlayManager", "Closing overlay (inactive strategy): " + key);
                close();
            }
        }

        synchronized void close() {
            if (instance == null)
                return;

            prog.util.Logger.info("OverlayManager", "Closing overlay: " + key);

            // Save position if draggable
            if (instance instanceof DraggableOverlay) {
                ((DraggableOverlay) instance).saveCurrentPosition();
            }

            // Set doit = false via reflection
            try {
                java.lang.reflect.Field doitField = instance.getClass().getField("doit");
                doitField.setBoolean(instance, false);
            } catch (Exception e) {
                /* ignore */ }

            // Dispose if Window
            if (instance instanceof java.awt.Window) {
                ((java.awt.Window) instance).dispose();
                prog.util.Logger.info("OverlayManager", "Disposed window: " + key);
            }

            if (thread != null) {
                thread.interrupt();
            }
            instance = null;
            thread = null;
        }
    }

    /**
     * Fluent API to add interest to the last registered entry.
     */
    public OverlayManager withInterest(String... prefixes) {
        // Get the last added entry (insertion order preserved by LinkedHashMap)
        if (!entries.isEmpty()) {
            String lastKey = null;
            for (String k : entries.keySet())
                lastKey = k;

            OverlayEntry<?> entry = entries.get(lastKey);
            if (entry != null) {
                for (String p : prefixes) {
                    entry.addInterest(p);
                }
            }
        }
        return this;
    }
}
