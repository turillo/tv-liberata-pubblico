package com.gathin.tvhome;

/**
 * 1.4.1, the room "Da guardare" may use, as plain arithmetic (WatchSpaceTest runs it for the TVs at home).
 * The room runs from the top of the grid's box (the clock, weather, Christmas lines and quote are above it) down to the
 * dock's visual top: its band and a focused tile's zoom included. The row keeps {@link #DOCK_GAP_DP} from that edge.
 * Too little room: first the cards get lower, then the ratings row goes, and only then is the row hidden.
 * When the apps grid scrolls (Down to the rows under the dock), the row moves up with the dock and fades out before
 * it reaches the clock: it never draws over an app.
 */
final class WatchSpace {

    /** The tallest card, and the lowest one with every line (ratings included) or with the ratings row dropped. */
    static final float MAX_CARD_DP = 170, FULL_CARD_DP = 132, MIN_CARD_DP = 100;
    /** "Da guardare" with its tabs, the gap under it, the minimum gap above the dock, the gap under the clock. */
    static final float HEAD_DP = 34, HEAD_GAP_DP = 12, DOCK_GAP_DP = 16, TOP_GAP_DP = 8;
    /** Between cards, the row's side padding, and how far it fades once it starts to reach the clock. */
    static final float CARD_GAP_DP = 14, SIDE_DP = 10, FADE_DP = 48;

    private WatchSpace() {
    }

    /** What fits: the card height in pixels, whether the ratings row stays, whether the row is there at all. */
    static final class Plan {
        final int cardH;
        final boolean ratings, shown;

        Plan(int cardH, boolean ratings, boolean shown) {
            this.cardH = cardH;
            this.ratings = ratings;
            this.shown = shown;
        }
    }

    /**
     * {@code room}: pixels from the box's top to the dock's visual top, {@code width} the row's width, {@code count}
     * the titles in the row (4 to 6), {@code fontScale} the system's text size (the text lines grow with it).
     */
    static Plan plan(int room, int width, int count, float density, float fontScale) {
        float text = Math.max(1f, fontScale);
        int n = Math.max(1, count);
        float inner = width - 2 * SIDE_DP * density;
        int byWidth = (int) ((inner - (n - 1) * CARD_GAP_DP * density) / (16f / 9f + (n - 1) * 2f / 3f));
        int byHeight = room - px(HEAD_DP * text + HEAD_GAP_DP + DOCK_GAP_DP + TOP_GAP_DP, density);
        int cardH = Math.min(Math.min(byWidth, byHeight), px(MAX_CARD_DP, density));
        if (width <= 0 || cardH < px(MIN_CARD_DP * text, density)) return new Plan(0, false, false);
        return new Plan(cardH, cardH >= px(FULL_CARD_DP * text, density), true);
    }

    /** The row's own height in the box: everything above the dock's edge but the gap. */
    static int rowHeight(int room, float density) {
        return Math.max(0, room - px(DOCK_GAP_DP, density));
    }

    /**
     * The grid scrolled: the dock's visual top is {@code dockNow}, it was {@code dockRest} when the row was fitted.
     * The row moves up as much as the dock did (never down), so the gap between them stays.
     */
    static float shift(int dockNow, int dockRest) {
        return Math.min(0, dockNow - dockRest);
    }

    /**
     * How visible the row is after a {@code shift}: {@code spare} is the empty room above its content. It is whole
     * while the content stays under the clock, then fades out over {@link #FADE_DP}.
     */
    static float alpha(float shift, int spare, float density) {
        float over = -shift - Math.max(0, spare);
        if (over <= 0) return 1f;
        return Math.max(0f, 1f - over / (FADE_DP * density));
    }

    /**
     * How far above a dock tile's layout top the dock draws: the band around the tiles ({@code bandPx}), or a focused
     * tile zoomed by {@code focusScale} (plus a little overshoot), lifted 4 dp, with the focus glass's 6 dp glow.
     */
    static int dockReach(int cardH, float focusScale, float bandPx, float density) {
        float zoom = cardH * (focusScale + 0.03f - 1f) / 2f + (4 + 6) * density;
        return (int) Math.ceil(Math.max(Math.max(0f, zoom), bandPx));
    }

    /** 1.4.2: the cards sized to fit on screen at once (one wide, the others posters); the rest of the row scrolls. */
    static final int ON_SCREEN = 5;

    /**
     * 1.4.2, where card {@code i} of {@code n} (the wide one; the others are posters) should sit in the row, in px from
     * its left edge: second, so the one before it still peeks; the first at the start; near the end, so that the last
     * card ends on the right edge (no empty room after it, no card cut off); never before the row's start.
     */
    static int cardLeft(int i, int n, int poster, int wide, int gap, int viewWidth) {
        if (i <= 0 || n <= 0) return 0;
        int step = poster + gap;
        int remaining = wide + (n - 1 - i) * step;   // this card and the ones after it
        int left = Math.max(step, viewWidth - remaining);
        return Math.min(left, i * step);
    }

    static int px(float dp, float density) {
        return Math.round(dp * density);
    }
}
