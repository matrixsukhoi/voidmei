public class TestOverlayVisibilityRace {
    public static void main(String[] args) throws Exception {
        long hideRequest = 1;
        long showRequest = 2;

        assertFalse(prog.AlwaysOnTopCoordinator.isCurrentVisibilityRequest(hideRequest, showRequest),
                "旧 hide 在新 show 后必须失效");
        assertTrue(prog.AlwaysOnTopCoordinator.isCurrentVisibilityRequest(showRequest, showRequest),
                "最新 show 请求必须仍有效");

        long nextHideRequest = 3;
        assertFalse(prog.AlwaysOnTopCoordinator.isCurrentVisibilityRequest(showRequest, nextHideRequest),
                "新一轮 hide 后旧 show 也必须失效");

        prog.AlwaysOnTopCoordinator coordinator = prog.AlwaysOnTopCoordinator.getInstance();
        java.awt.Frame window = new java.awt.Frame();
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            coordinator.registerOverlay(window);
            window.setVisible(true);
        });
        java.util.concurrent.CountDownLatch edtBlocked = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch releaseEdt = new java.util.concurrent.CountDownLatch(1);
        javax.swing.SwingUtilities.invokeLater(() -> {
            edtBlocked.countDown();
            try {
                releaseEdt.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        });
        edtBlocked.await();
        coordinator.hideAllOverlays();
        coordinator.showAllOverlays();
        releaseEdt.countDown();
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            try {
                if (!window.isVisible()) throw new AssertionError("新 show 应覆盖队列中的旧 hide");
            } finally {
                coordinator.unregisterOverlay(window);
                window.dispose();
            }
        });

        System.out.println("Overlay visibility race tests passed.");
    }

    private static void assertTrue(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void assertFalse(boolean value, String message) {
        assertTrue(!value, message);
    }
}
