package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 1.4.1, "Da guardare" never covers the apps row: the room between the clock block and the dock, for the screens at
 * home (Sony and the kitchen Fire TV: 1920x1080 at 2.0; a Google TV at 2.0 with large text; a 720p Google TV at 1.33),
 * with and without the news ticker and the Christmas lines, 4 to 6 titles, and the grid scrolled to the rows below.
 */
public class WatchSpaceTest {

    private static final int COLUMNS = 6;

    /** One Home: the box under the clock is {@code boxW} x {@code boxH} pixels (MainActivity's grid box). */
    private static final class Home {
        final float density, fontScale;
        final int boxW, boxH;

        Home(float density, float fontScale, int boxW, int boxH) {
            this.density = density;
            this.fontScale = fontScale;
            this.boxW = boxW;
            this.boxH = boxH;
        }

        int dp(float v) {
            return Math.round(v * density);
        }

        /** The dock card's height, as AppAdapter sizes it for this width (rows_below_dock 0). */
        int cardH() {
            int inner = boxW - 2 * dp(10);
            return AppAdapter.tileHeightPx(AppAdapter.tileWidthPx(inner, COLUMNS, density));
        }

        /** MainActivity's grid padding: the dock pushed to the bottom, the personal header's 50 dp on. */
        int want() {
            int itemH = AppAdapter.itemHeightPx(cardH(), density);
            int dockRow = itemH + dp(AppAdapter.DOCK_EXTRA_DP);
            return boxH - dockRow - dp(AppAdapter.BOTTOM_ROOM_DP) + dp(50);
        }

        /** The dock card's layout top at rest: padding, DockDecoration's 6 dp, the card's 8 dp margin in its item. */
        int cardTop() {
            return want() + dp(6) + dp(8);
        }

        /** MainActivity.dockTop(true): the band (14 dp, or the even padding) or the focused zoom, whichever is higher. */
        int dockTop(boolean even) {
            int inner = boxW - 2 * dp(10);
            int tileW = AppAdapter.tileWidthPx(inner, COLUMNS, density);
            float band = even ? Math.max(14 * density, DockDecoration.evenPaddingPx(inner, COLUMNS, tileW, cardTop()))
                    : 14 * density;
            return cardTop() - WatchSpace.dockReach(cardH(), 1.12f, band, density);
        }
    }

    private static final Home SONY = new Home(2f, 1f, 1696, 681);            // ticker on, Christmas lines on
    private static final Home SONY_PLAIN = new Home(2f, 1f, 1696, 746);      // no ticker
    private static final Home KITCHEN = new Home(2f, 1f, 1696, 700);
    private static final Home GOOGLE_TV = new Home(2f, 1.15f, 1696, 681);   // larger text
    private static final Home GOOGLE_TV_720 = new Home(4f / 3f, 1f, 1130, 454);
    private static final Home[] ALL = {SONY, SONY_PLAIN, KITCHEN, GOOGLE_TV, GOOGLE_TV_720};

    @Test
    public void theRowFitsAboveTheDockWithItsGap() {
        for (Home h : ALL) {
            for (boolean even : new boolean[]{false, true}) {
                int dock = h.dockTop(even);
                // The zoomed tile and the band both stay at or under the dock's visual top.
                int zoomTop = h.cardTop() - Math.round(h.cardH() * 0.075f) - h.dp(4 + 6);
                assertTrue(zoomTop >= dock);
                for (int n = 4; n <= 6; n++) {
                    WatchSpace.Plan p = WatchSpace.plan(dock, h.boxW, n, h.density, h.fontScale);
                    assertTrue("shown " + h.boxH + " n=" + n, p.shown);
                    int rowBottom = WatchSpace.rowHeight(dock, h.density);
                    assertTrue(rowBottom <= dock - h.dp(WatchSpace.DOCK_GAP_DP));
                    // Tabs, gap and cards fit in the row with the clock's gap left above them.
                    int content = Math.round(WatchSpace.HEAD_DP * Math.max(1f, h.fontScale) * h.density)
                            + h.dp(WatchSpace.HEAD_GAP_DP) + p.cardH;
                    assertTrue(content + h.dp(WatchSpace.TOP_GAP_DP) <= rowBottom + 1);
                    assertTrue(p.cardH <= h.dp(WatchSpace.MAX_CARD_DP));
                }
            }
        }
    }

    @Test
    public void lessRoomLowersTheCardsThenDropsTheRatingsThenTheRow() {
        Home h = SONY;
        WatchSpace.Plan roomy = WatchSpace.plan(500, h.boxW, 5, h.density, 1f);
        assertTrue(roomy.shown && roomy.ratings);
        assertEquals(h.dp(WatchSpace.MAX_CARD_DP), roomy.cardH);
        WatchSpace.Plan lower = WatchSpace.plan(420, h.boxW, 5, h.density, 1f);
        assertTrue(lower.shown && lower.ratings && lower.cardH < roomy.cardH);
        WatchSpace.Plan noRatings = WatchSpace.plan(340, h.boxW, 5, h.density, 1f);
        assertTrue(noRatings.shown);
        assertFalse(noRatings.ratings);
        WatchSpace.Plan gone = WatchSpace.plan(250, h.boxW, 5, h.density, 1f);
        assertFalse(gone.shown);
        assertFalse(WatchSpace.plan(0, h.boxW, 5, h.density, 1f).shown);
        assertFalse(WatchSpace.plan(500, 0, 5, h.density, 1f).shown);
    }

    @Test
    public void scrolledGridMovesTheRowUpAndFadesItBeforeTheClock() {
        for (Home h : ALL) {
            int rest = h.dockTop(false);
            WatchSpace.Plan p = WatchSpace.plan(rest, h.boxW, 5, h.density, h.fontScale);
            int rowH = WatchSpace.rowHeight(rest, h.density);
            int content = Math.round(WatchSpace.HEAD_DP * Math.max(1f, h.fontScale) * h.density)
                    + h.dp(WatchSpace.HEAD_GAP_DP) + p.cardH;
            int spare = rowH - content;
            float lastAlpha = 1f;
            for (int scroll = 0; scroll <= 800; scroll += 3) {
                int now = rest - scroll;
                float shift = WatchSpace.shift(now, rest);
                // Never over the apps: the row's bottom keeps the gap from the dock wherever it is.
                assertTrue(rowH + shift <= now - h.dp(WatchSpace.DOCK_GAP_DP) + 0.5f);
                float a = WatchSpace.alpha(shift, spare, h.density);
                assertTrue(a <= lastAlpha);
                lastAlpha = a;
                // Whole while the content is under the clock; gone before it has moved a fade's length above it.
                float contentTop = spare + shift;
                if (contentTop >= 0) assertEquals(1f, a, 0f);
                if (contentTop <= -h.dp(WatchSpace.FADE_DP)) assertEquals(0f, a, 0f);
            }
        }
        // The dock never pushes the row down.
        assertEquals(0f, WatchSpace.shift(500, 480), 0f);
    }
}
