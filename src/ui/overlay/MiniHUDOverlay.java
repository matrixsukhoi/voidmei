package ui.overlay;

import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;

import prog.Application;
import prog.audio.AlertPlayer;
import prog.config.HUDSettings;
import prog.config.MiniHudFieldCatalog;
import prog.frame.Frame;
import prog.util.Logger;
import ui.base.CanvasOverlay;
import ui.minihud.MiniHudDefaultLayout;
import ui.minihud.MiniHudDocument;
import ui.minihud.MiniHudLayoutCodec;
import ui.minihud.MiniHudLegacyMigrator;
import ui.minihud.MiniHudScene;
import ui.minihud.MiniHudSceneBuilder;
import ui.minihud.editor.MiniHudEditor;
import ui.minihud.editor.MiniHudEditorHost;

/**
 * MiniHUD: 自由画布, 每个组件存的都是绝对坐标。
 * 窗口贴着内容的包围盒; 编辑时四周多留一圈工作区。
 */
public class MiniHUDOverlay extends CanvasOverlay implements MiniHudEditorHost {
    private static final long serialVersionUID = 1L;
    private static final int LAYOUT_PADDING = 45;
    /** 大叉亮灭各占的时间 */
    private static final long BLINK_MS = 125;
    private static final BasicStroke CROSS_OUTER = new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final BasicStroke CROSS_INNER = new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    private final HUDSettings hudSettings;
    private MinimalHUDContext ctx;
    private MiniHudDocument doc;
    private MiniHudScene scene;
    private MiniHudEditor editor;
    private boolean editorEditing;
    private boolean settingsLayoutDebug;
    private Frame last;

    // 文档原点的屏幕锚点：内容增删/字体变化时保持 HUD 不整体漂移
    private int anchorX;
    private int anchorY;
    private boolean anchorInitialized;
    private int lastWorkX;
    private int lastWorkY;
    private int lastPadLeft = LAYOUT_PADDING;
    private boolean windowFrozen;

    public MiniHUDOverlay(HUDSettings settings) {
        super("MiniHUD");
        hudSettings = settings;
    }

    @Override
    protected void enablePreview() {
        showPreviewBackground();
        editor = new MiniHudEditor(this);
        editor.install(canvas);
    }

    @Override
    protected void draw(Graphics2D g) {
        scene.render(g);
        if (editor != null)
            editor.paint(g);
        if (last != null && last.fatal() && AlertPlayer.enabled(config)
                && System.currentTimeMillis() / BLINK_MS % 2 == 0)
            drawCross(g, getWidth(), getHeight());
    }

    /** 危及飞机时盖在整个 HUD 上的大叉 */
    private static void drawCross(Graphics2D g, int w, int h) {
        g.setStroke(CROSS_OUTER);
        g.setColor(Application.colorShadeShape);
        g.drawLine(2, 2, w - 2, h - 2);
        g.drawLine(w - 2, 2, 2, h - 2);
        g.setStroke(CROSS_INNER);
        g.setColor(Application.colorNum);
        g.drawLine(1, 1, w - 1, h - 1);
        g.drawLine(w - 1, 1, 1, h - 1);
    }

    @Override
    public void onFrame(Frame f) {
        last = f;
        scene.onFrame(f);
        // 机场增减会改变内容大小
        if (scene.syncPreferredSizes())
            layoutAndFit();
        repaint();
    }

    @Override
    public MiniHudScene getScene() {
        return scene;
    }

    @Override
    public MiniHudDocument getDoc() {
        return doc;
    }

    @Override
    public void setDoc(MiniHudDocument doc) {
        this.doc = doc != null ? doc : MiniHudDefaultLayout.create();
    }

    @Override
    public MinimalHUDContext getCtx() {
        return ctx;
    }

    @Override
    public boolean isPreviewMode() {
        return preview;
    }

    @Override
    public void commitLayout() {
        hudSettings.saveMiniHudLayout(MiniHudLayoutCodec.encode(doc));
        // 组件移动可能改变内容包围盒并带动窗口位置；同步保存新的窗口位置
        saveCurrentPosition();
    }

    @Override
    public void repaintEditor() {
        repaint();
    }

    @Override
    public Point getEditorLocation() {
        return getLocation();
    }

    @Override
    public void setEditorLocation(int x, int y) {
        setLocation(x, y);
    }

    @Override
    public void saveEditorWindowPosition() {
        updateAnchorFromWindow();
        saveCurrentPosition();
    }

    @Override
    public void saveCurrentPosition() {
        // 持久化“只读态窗口位置”，而不是编辑工作区窗口位置：
        // 编辑态窗口额外含工作区余量，直接存左上角会让重启后的 HUD 漂移。
        int sx = getLocation().x;
        int sy = getLocation().y;
        if (anchorInitialized && scene != null) {
            // 换算必须用与显隐无关的静态内容原点，且与 layoutAndFit 里还原锚点的
            // 口径一致：否则机场面板等运行时显隐每进出一次就让保存位置漂移一段
            Rectangle b = scene.bounds(true);
            sx = anchorX - staticPadLeftForScene() + b.x;
            sy = anchorY - LAYOUT_PADDING + b.y;
        }
        hudSettings.saveWindowPosition(sx, sy);
    }

    private int padLeftForScene() {
        return scene != null ? Math.max(LAYOUT_PADDING, scene.getMaxDrawPadLeft()) : LAYOUT_PADDING;
    }

    /** 位置换算用的稳定左余量（忽略运行时显隐），与 saveCurrentPosition 成对使用。 */
    private int staticPadLeftForScene() {
        return scene != null ? Math.max(LAYOUT_PADDING, scene.getStaticMaxDrawPadLeft()) : LAYOUT_PADDING;
    }

    private void updateAnchorFromWindow() {
        anchorX = getX() + lastPadLeft - lastWorkX;
        anchorY = getY() + LAYOUT_PADDING - lastWorkY;
        anchorInitialized = true;
    }

    @Override
    public void reinitConfig() {
        if (editor != null && editor.isDragging())
            return;

        ctx = MinimalHUDContext.create(hudSettings);
        String encoded = hudSettings.getMiniHudLayout();
        MiniHudDocument decoded = MiniHudLayoutCodec.decode(encoded);
        if (decoded == null && encoded != null && encoded.startsWith("V1;"))
            decoded = MiniHudLegacyMigrator.fromV1(encoded);
        if (decoded == null) {
            if (encoded != null && !encoded.isEmpty())
                Logger.warn("MinimalHUD", "MiniHUD 布局无效/版本过旧，回退默认布局");
            decoded = MiniHudDefaultLayout.create();
        }
        // V2 → V3：机场面板从原生面板改为画布组件，旧布局补一个机场组件并落盘
        if (decoded.version < MiniHudDocument.VERSION) {
            MiniHudDefaultLayout.ensureAirfieldWidget(decoded);
            decoded.version = MiniHudDocument.VERSION;
            hudSettings.saveMiniHudLayout(MiniHudLayoutCodec.encode(decoded));
        }
        doc = decoded;

        buildScene();
        layoutAndFit();
        // 字体/缩放变化会改变包围盒并移动窗口，保存新位置避免重启漂移
        saveCurrentPosition();
        repaint();
    }

    private void buildScene() {
        settingsLayoutDebug = hudSettings.getBool("enableLayoutDebug", false);
        scene = MiniHudSceneBuilder.build(doc, ctx, hudSettings, hudSettings.getMiniHudFieldCatalog(), preview);
        applyLayoutDebug();
        if (last != null)
            scene.onFrame(last);
    }

    private void applyLayoutDebug() {
        if (scene != null)
            scene.setDebug(editorEditing || settingsLayoutDebug);
    }

    @Override
    public void setEditorEditing(boolean editing) {
        if (editorEditing == editing)
            return;
        editorEditing = editing;
        applyLayoutDebug();
        layoutAndFit();
        repaint();
    }

    @Override
    public void setWindowFrozen(boolean frozen) {
        this.windowFrozen = frozen;
        if (!frozen)
            layoutAndFit();
    }

    @Override
    public void rebuildSceneFromDoc() {
        if (doc == null || ctx == null)
            return;
        buildScene();
        layoutAndFit();
        repaint();
    }

    @Override
    public void refreshLayout() {
        if (scene == null)
            return;
        scene.layout();
        repaint();
    }

    @Override
    public void resetToDefaultLayout() {
        doc = MiniHudDefaultLayout.create();
        rebuildSceneFromDoc();
        commitLayout();
    }

    @Override
    public MiniHudFieldCatalog getFieldCatalog() {
        return hudSettings.getMiniHudFieldCatalog();
    }

    @Override
    public Component getEditorComponent() {
        return canvas;
    }

    /**
     * 解算场景并按内容包围盒设置窗口。
     * 编辑态在内容外留工作区余量，游戏态紧贴内容，避免透明区域过大。
     */
    private void layoutAndFit() {
        if (scene == null || ctx == null)
            return;
        scene.layout();
        if (windowFrozen) {
            repaint();
            return;
        }

        Rectangle b = scene.bounds(editorEditing);
        int margin = editorEditing ? Math.max(60, ctx.hudFontSize * 3) : 0;
        int workX = b.x - margin;
        int workY = b.y - margin;
        int workW = b.width + margin * 2;
        int workH = b.height + margin * 2;

        int padLeft = padLeftForScene();
        int windowW = workW + padLeft + LAYOUT_PADDING;
        int windowH = workH + LAYOUT_PADDING * 2;
        // 预览工具条/最小可操作区域
        if (preview) {
            int minW = Math.max(260, ctx.hudFontSize * 12);
            if (windowW < minW)
                windowW = minW;
            if (windowH < 90)
                windowH = 90;
        }

        if (!anchorInitialized) {
            // 从保存的窗口位置还原画布锚点。必须用静态内容原点（含隐藏组件），
            // 与 saveCurrentPosition 的存储口径严格互逆；这里若用动态包围盒，
            // 初始化时机场面板尚未有数据，每次进出就会整体偏移一段。
            Rectangle origin = scene.bounds(true);
            anchorX = ctx.windowX + staticPadLeftForScene() - origin.x;
            anchorY = ctx.windowY + LAYOUT_PADDING - origin.y;
            anchorInitialized = true;
        }
        int wx = anchorX - padLeft + workX;
        int wy = anchorY - LAYOUT_PADDING + workY;
        lastWorkX = workX;
        lastWorkY = workY;
        lastPadLeft = padLeft;

        int offsetX = padLeft - workX;
        int offsetY = LAYOUT_PADDING - workY;
        scene.setOffset(offsetX, offsetY);
        setBounds(wx, wy, windowW, windowH);
    }

    @Override
    public void dispose() {
        if (editor != null)
            editor.dispose();
        super.dispose();
    }
}
