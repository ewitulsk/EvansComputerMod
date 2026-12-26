package com.example.evanscomputermod.computer.display;

import com.example.evanscomputermod.computer.FramebufferDiffTracker;
import com.example.evanscomputermod.computer.TerminalDisplay;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The program-facing display controller: ownership, formats, single vs.
 * double buffering, rectangle checks and the vblank clock.
 */
class DisplayDeviceTest {

    private static final DisplayDevice.RefreshLimits LIMITS = new DisplayDevice.RefreshLimits() {
        @Override public int defaultHz() { return 30; }
        @Override public int maxHz() { return 60; }
    };

    private final TerminalDisplay scanout = new TerminalDisplay();
    private final AtomicInteger frames = new AtomicInteger();
    private final AtomicInteger releases = new AtomicInteger();
    private final DisplayDevice dev = new DisplayDevice("test", () -> scanout, 640 * 400 * 4,
            LIMITS, frames::incrementAndGet, releases::incrementAndGet);

    @Test
    void initTakesOwnershipAndOtherProgramsAreBusy() {
        assertEquals(DisplayDevice.OK, dev.init(5, 240, 160, TerminalDisplay.PIXEL_FORMAT_RGB565, 0));
        assertEquals(5, dev.ownerPid());
        assertEquals(DisplayDevice.E_BUSY, dev.init(6, 10, 10, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0));
        assertEquals(DisplayDevice.E_NOT_OWNER,
                dev.blit(6, 0, 0, 1, 1, new byte[2], TerminalDisplay.PIXEL_FORMAT_RGB565));
        // The scanout shows the new mode straight away.
        assertEquals(1, scanout.getDisplayMode());
        assertEquals(240, scanout.getGfxWidth());
        assertEquals(TerminalDisplay.PIXEL_FORMAT_RGB565, scanout.getPixelFormat());
        assertEquals(240 * 160 * 2, scanout.getPixelData().length);
    }

    @Test
    void singleBufferedBlitIsVisibleImmediately() {
        dev.init(1, 4, 2, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0);
        int before = scanout.getPixelDirtyCounter();
        assertEquals(DisplayDevice.OK,
                dev.blit(1, 1, 1, 2, 1, new byte[]{7, 9}, TerminalDisplay.PIXEL_FORMAT_INDEXED8));
        assertArrayEquals(new byte[]{0, 0, 0, 0, 0, 7, 9, 0}, scanout.getPixelData());
        assertTrue(scanout.getPixelDirtyCounter() > before);
    }

    @Test
    void doubleBufferedBlitWaitsForPresent() {
        dev.init(1, 2, 2, TerminalDisplay.PIXEL_FORMAT_INDEXED8, DisplayDevice.FLAG_DOUBLE_BUFFER);
        dev.blit(1, 0, 0, 2, 2, new byte[]{1, 2, 3, 4}, TerminalDisplay.PIXEL_FORMAT_INDEXED8);
        assertArrayEquals(new byte[4], scanout.getPixelData(), "back buffer must not be visible yet");
        long n = dev.present(1, 0);
        assertTrue(n > 0);
        assertArrayEquals(new byte[]{1, 2, 3, 4}, scanout.getPixelData());
    }

    @Test
    void blitRejectsWrongFormatAndOutOfBoundsRects() {
        dev.init(1, 4, 4, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0);
        // An RGBA blit into an indexed display used to be written at 4x stride.
        assertEquals(DisplayDevice.E_INVALID,
                dev.blit(1, 0, 0, 1, 1, new byte[4], TerminalDisplay.PIXEL_FORMAT_RGBA8888));
        assertEquals(DisplayDevice.E_INVALID,
                dev.blit(1, 3, 3, 2, 2, new byte[4], TerminalDisplay.PIXEL_FORMAT_INDEXED8));
        assertEquals(DisplayDevice.E_INVALID,
                dev.blit(1, 0, 0, 2, 2, new byte[3], TerminalDisplay.PIXEL_FORMAT_INDEXED8));
    }

    @Test
    void oversizedModesAreRejected() {
        assertEquals(DisplayDevice.E_INVALID, dev.init(1, 4096, 4096, TerminalDisplay.PIXEL_FORMAT_RGBA8888, 0));
        assertEquals(DisplayDevice.E_INVALID, dev.init(1, 0, 10, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0));
        assertEquals(DisplayDevice.E_INVALID, dev.init(1, 10, 10, 9, 0));
        assertEquals(DisplayDevice.KERNEL, dev.ownerPid());
    }

    @Test
    void releaseAndTextModeHandTheDisplayBack() {
        dev.init(3, 8, 8, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0);
        dev.release(4); // not the owner: no effect
        assertEquals(3, dev.ownerPid());
        dev.release(3);
        assertEquals(DisplayDevice.KERNEL, dev.ownerPid());
        assertEquals(1, releases.get());

        dev.init(3, 8, 8, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0);
        assertEquals(DisplayDevice.OK, dev.setMode(3, 0));
        assertEquals(DisplayDevice.KERNEL, dev.ownerPid());
        assertEquals(2, releases.get());
    }

    @Test
    void legacyFormatThenInitKeepsTheFormat() {
        // The old `player screen` order: set the format, then gfx_init.
        assertEquals(DisplayDevice.OK, dev.setFormat(2, TerminalDisplay.PIXEL_FORMAT_RGBA8888));
        assertEquals(DisplayDevice.OK, dev.initLegacy(2, 16, 9));
        assertEquals(TerminalDisplay.PIXEL_FORMAT_RGBA8888, scanout.getPixelFormat());
        assertEquals(16 * 9 * 4, scanout.getPixelData().length);
    }

    @Test
    void pushFrameResizesToTheFrame() {
        byte[] rgba = new byte[3 * 2 * 4];
        rgba[0] = 42;
        assertEquals(DisplayDevice.OK, dev.pushFrame(9, 3, 2, TerminalDisplay.PIXEL_FORMAT_RGBA8888, rgba));
        assertEquals(9, dev.ownerPid());
        assertEquals(3, scanout.getGfxWidth());
        assertEquals(42, scanout.getPixelData()[0]);
    }

    @Test
    void paletteChangesReachTheScanout() {
        dev.init(1, 2, 2, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0);
        assertEquals(DisplayDevice.OK, dev.setPalette(1, 5, new byte[]{(byte) 0x12, (byte) 0x34, (byte) 0x56}));
        assertEquals(0xFF123456, scanout.getPalette()[5]);
        assertEquals(DisplayDevice.E_INVALID, dev.setPalette(1, 255, new byte[6]));
    }

    /**
     * Limits follow the display's panel tier: the framebuffer cap and the
     * refresh cap are read on every call, and a swap to a lower tier takes the
     * display from a program whose framebuffer no longer fits.
     */
    @Test
    void limitsFollowThePanelTier() {
        PanelTier[] tier = {PanelTier.HD};
        int[] releasedFor = {0};
        DisplayDevice tiered = new DisplayDevice("tiered", () -> scanout,
                () -> tier[0].modes().terminalMaxBytes(),
                new DisplayDevice.RefreshLimits() {
                    @Override public int defaultHz() { return Math.min(30, maxHz()); }
                    @Override public int maxHz() { return Math.min(60, tier[0].modes().refreshHz()); }
                }, () -> {}, () -> releasedFor[0]++)
                .withMaxSize(() -> tier[0].modes().terminal().gfxWidth(), () -> tier[0].modes().terminal().gfxHeight());
        // Tier 3: 1280x800 RGBA fits, 60 Hz.
        assertEquals(DisplayDevice.OK, tiered.init(1, 1280, 800, TerminalDisplay.PIXEL_FORMAT_RGBA8888, 0));
        assertEquals(60, tiered.setRefresh(1, 60));
        assertFalse(tiered.enforceLimits(), "still fits at Tier 3");
        // Swap to Tier 1: 320x200 max, 20 Hz; the big framebuffer loses the display.
        tier[0] = PanelTier.PHOSPHOR;
        assertEquals(20, tiered.refreshHz(), "refresh is clamped to the new tier at once");
        assertTrue(tiered.enforceLimits());
        assertEquals(1, releasedFor[0]);
        assertEquals(DisplayDevice.KERNEL, tiered.ownerPid());
        assertEquals(DisplayDevice.E_INVALID, tiered.init(1, 640, 400, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0),
                "640x400 is beyond a Phosphor panel");
        assertEquals(DisplayDevice.OK, tiered.init(1, 320, 200, TerminalDisplay.PIXEL_FORMAT_RGBA8888, 0));
        // Tier 2 matches the limits from before tiers: 640x400 RGBA, up to 60 Hz.
        tier[0] = PanelTier.COLOR_LCD;
        assertEquals(640 * 400 * 4, PanelTier.COLOR_LCD.modes().terminalMaxBytes());
        assertEquals(60, tiered.setRefresh(1, 60));
        var m = PanelTier.COLOR_LCD.modes();
        assertEquals(160, m.terminal().textCols());
        assertEquals(50, m.terminal().textRows());
        assertEquals(128, m.screenTileW());
        assertEquals(640, m.screenMaxW());
        assertEquals(80, PanelTier.PHOSPHOR.modes().terminal().textCols());
        assertEquals("medium", PanelTier.HD.modes().terminal().sizeClass());
        assertEquals(2, PanelTier.HD.modes().terminal().scale());
        assertEquals(240, PanelTier.HD.modes().phone().logicalWidth());
    }

    @Test
    void refreshIsClampedToTheServerMaximum() {
        dev.init(1, 2, 2, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0);
        assertEquals(30, dev.refreshHz());
        assertEquals(60, dev.setRefresh(1, 240));
        assertEquals(1, dev.setRefresh(1, 0));
    }

    @Test
    void waitVblankWaitsAboutOnePeriod() {
        dev.init(1, 2, 2, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0);
        dev.setRefresh(1, 50); // 20 ms
        long a = dev.waitVblank();
        long t0 = System.nanoTime();
        long b = dev.waitVblank();
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000;
        assertEquals(a + 1, b);
        assertTrue(elapsedMs >= 15 && elapsedMs < 200, "waited " + elapsedMs + " ms");
    }

    @Test
    void interruptedVblankWaitReturnsAnError() throws Exception {
        dev.init(1, 2, 2, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0);
        dev.setRefresh(1, 1);
        long[] result = new long[1];
        Thread t = new Thread(() -> result[0] = dev.waitVblank());
        t.start();
        Thread.sleep(50);
        t.interrupt();
        t.join(2000);
        assertEquals(DisplayDevice.E_INTERRUPTED, result[0]);
    }

    @Test
    void rgb565FramesDiffAndShipAsTwoBytesPerPixel() {
        dev.init(1, 32, 16, TerminalDisplay.PIXEL_FORMAT_RGB565, 0);
        FramebufferDiffTracker tracker = new FramebufferDiffTracker();
        tracker.commitShadow(scanout);
        byte[] px = {(byte) 0xFF, (byte) 0xFF};
        dev.blit(1, 20, 3, 1, 1, px, TerminalDisplay.PIXEL_FORMAT_RGB565);
        FramebufferDiffTracker.GfxDelta delta = tracker.computeGfxDelta(scanout);
        assertNotNull(delta);
        assertEquals(1, delta.changedTileIndices().size());
        assertEquals(1, delta.changedTileIndices().get(0)); // second 16x16 tile in the top row
        assertEquals(16 * 16 * 2, delta.changedTileData().get(0).length);
    }

    @Test
    void singleBufferedBlitsCopyOnlyTheirRectangles() {
        int w = 320, h = 200;
        dev.init(1, w, h, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0);
        long afterInit = scanout.getScanoutBytes();
        assertEquals((long) w * h, afterInit, "init scans out the cleared frame once");
        byte[] expected = new byte[w * h];
        byte[] rect = new byte[8 * 8];
        for (int i = 0; i < 40; i++) {
            java.util.Arrays.fill(rect, (byte) (i + 1));
            int x = (i * 37) % (w - 8), y = (i * 23) % (h - 8);
            assertEquals(DisplayDevice.OK, dev.blit(1, x, y, 8, 8, rect, TerminalDisplay.PIXEL_FORMAT_INDEXED8));
            for (int r = 0; r < 8; r++) java.util.Arrays.fill(expected, (y + r) * w + x, (y + r) * w + x + 8, (byte) (i + 1));
        }
        // 40 blits of 8x8 = 40 copies of 64 bytes, not 40 frames of 64000.
        assertEquals(40L * 64, scanout.getScanoutBytes() - afterInit);
        assertArrayEquals(expected, scanout.getPixelData());
        assertEquals(41, dev.info().presented());
    }

    @Test
    void rectScanoutFallsBackToAFullFrameWhenTheScanoutChanged() {
        dev.init(1, 16, 8, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0);
        dev.blit(1, 0, 0, 2, 1, new byte[]{3, 3}, TerminalDisplay.PIXEL_FORMAT_INDEXED8);
        // Something else reshaped the scanout (a keyframe of another size, the kernel):
        scanout.setGfxFrame(1, 4, 4, TerminalDisplay.PIXEL_FORMAT_INDEXED8, null, new byte[16]);
        long before = scanout.getScanoutBytes();
        dev.blit(1, 5, 5, 1, 1, new byte[]{9}, TerminalDisplay.PIXEL_FORMAT_INDEXED8);
        assertEquals(16 * 8, scanout.getScanoutBytes() - before, "whole frame, to restore the program's picture");
        assertEquals(16, scanout.getGfxWidth());
        assertEquals(3, scanout.getPixelData()[0]);
        assertEquals(9, scanout.getPixelData()[5 * 16 + 5]);
        // A palette change also goes out with a full frame (it changes every pixel's colour).
        dev.setPalette(1, 0, new byte[]{1, 2, 3});
        before = scanout.getScanoutBytes();
        dev.blit(1, 0, 0, 1, 1, new byte[]{1}, TerminalDisplay.PIXEL_FORMAT_INDEXED8);
        assertEquals(1, scanout.getScanoutBytes() - before, "palette was scanned out with setPalette");
    }

    /**
     * The display pump reads the hint while it holds the scanout's monitor; a program's frame takes the device's
     * monitor and then the scanout's. If the hint needed the device's monitor too, the two would deadlock and the
     * whole computer would freeze in the middle of a video.
     */
    @Test
    void theSyncPassReadsTheHintWhileAProgramScansOut() throws Exception {
        dev.init(1, 16, 8, TerminalDisplay.PIXEL_FORMAT_INDEXED8, 0);
        Thread program = new Thread(() -> dev.blit(1, 0, 0, 1, 1, new byte[]{3}, TerminalDisplay.PIXEL_FORMAT_INDEXED8), "program");
        Thread pump = new Thread(() -> {
            synchronized (scanout) {
                program.start();
                while (program.getState() != Thread.State.BLOCKED) Thread.onSpinWait();
                dev.hint();
            }
        }, "pump");
        program.setDaemon(true);
        pump.setDaemon(true);
        pump.start();
        pump.join(5_000);
        assertFalse(pump.isAlive(), "the pump and the program wait for each other");
        program.join(5_000);
        assertFalse(program.isAlive(), "the program's frame is shown");
    }
}
