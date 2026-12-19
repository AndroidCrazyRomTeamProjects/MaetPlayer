package org.crazyromteam.maetplayer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class SpiFrameSplitterTest {

    @Test
    public void resolveKnownLpmGrids() {
        SpiFrameSplitter.GridSpec newVi = SpiFrameSplitter.INSTANCE.resolveKnownLpmGrid("new_vi_level_0_1.spi", 3300, 1005);
        assertNotNull(newVi);
        assertEquals(5, newVi.getCols());
        assertEquals(5, newVi.getRows());
        assertEquals(660, newVi.getTileWidth());
        assertEquals(201, newVi.getTileHeight());

        SpiFrameSplitter.GridSpec oneUi4 = SpiFrameSplitter.INSTANCE.resolveKnownLpmGrid("charging_vi_level1.spi", 2200, 800);
        assertNotNull(oneUi4);
        assertEquals(11, oneUi4.getCols());
        assertEquals(4, oneUi4.getRows());
        assertEquals(44, oneUi4.getFrameCount());

        SpiFrameSplitter.GridSpec pct = SpiFrameSplitter.INSTANCE.resolveKnownLpmGrid("percentage.spi", 640, 80);
        assertNotNull(pct);
        assertEquals(10, pct.getCols());
        assertEquals(1, pct.getRows());

        SpiFrameSplitter.GridSpec full100 = SpiFrameSplitter.INSTANCE.resolveKnownLpmGrid("new_vi_0_100.spi", 660, 201);
        assertNotNull(full100);
        assertEquals(1, full100.getCols());
        assertEquals(1, full100.getRows());

        SpiFrameSplitter.GridSpec unknown = SpiFrameSplitter.INSTANCE.resolveKnownLpmGrid("custom_sheet.spi", 3300, 1005);
        assertNull(unknown);
    }

    @Test
    public void detects5x5TouchingPillSheetWithoutOverSplitting() {
        // Synthetic 1650x505 (5x5 tiles of 330x101) rounded pills touching vertically,
        // matching the exact geometry of new_vi_level_0_1.spi (3300x1005 -> 660x201).
        int cols = 5, rows = 5;
        int tw = 330, th = 100;
        int w = cols * tw;
        int h = rows * th;
        int[] pixels = new int[w * h];

        int bg = 0xFF000000;
        int pillGray = 0xFF282828;
        int greenFill = 0xFF2ECC71;
        int whiteIcon = 0xFFFFFFFF;

        for (int i = 0; i < pixels.length; i++) pixels[i] = bg;

        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int ox = c * tw;
                int oy = r * th;
                int frameIdx = r * cols + c;
                int fillWidth = (int) (tw * (0.08 + 0.03 * frameIdx));
                int rad = th / 2;
                for (int y = 0; y < th; y++) {
                    for (int x = 0; x < tw; x++) {
                        boolean inside = false;
                        if (x >= rad && x < tw - rad) {
                            inside = true;
                        } else {
                            int cx = x < rad ? rad : tw - rad;
                            int dx = x - cx;
                            int dy = y - rad;
                            inside = (dx * dx + dy * dy) <= (rad * rad);
                        }
                        if (inside) {
                            int color = x < fillWidth ? greenFill : pillGray;
                            // Lightning circle icon on left
                            int icx = 60, icy = th / 2, ir = 28;
                            if ((x - icx) * (x - icx) + (y - icy) * (y - icy) <= ir * ir) {
                                color = whiteIcon;
                            }
                            pixels[(oy + y) * w + (ox + x)] = color;
                        }
                    }
                }
            }
        }

        SpiFrameSplitter.GridSpec detected = SpiFrameSplitter.INSTANCE.detectSpriteGridFromPixels(pixels, w, h, null);
        assertEquals(5, detected.getCols());
        assertEquals(5, detected.getRows());
    }

    @Test
    public void keepsSingleCenteredIconAs1x1() {
        int w = 400, h = 400;
        int[] pixels = new int[w * h];
        for (int i = 0; i < pixels.length; i++) pixels[i] = 0xFF000000;
        for (int y = 80; y < 320; y++) {
            for (int x = 80; x < 320; x++) {
                int dx = x - 200, dy = y - 200;
                if (dx * dx + dy * dy <= 110 * 110) {
                    pixels[y * w + x] = (dx * dx + dy * dy <= 50 * 50) ? 0xFFFFFFFF : 0xFF00C853;
                }
            }
        }
        SpiFrameSplitter.GridSpec detected = SpiFrameSplitter.INSTANCE.detectSpriteGridFromPixels(pixels, w, h, null);
        assertEquals(1, detected.getCols());
        assertEquals(1, detected.getRows());
    }
}
