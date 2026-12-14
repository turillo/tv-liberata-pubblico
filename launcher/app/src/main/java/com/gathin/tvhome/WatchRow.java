package com.gathin.tvhome;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 1.4.0, Home's "Da guardare" row: between the clock and the apps row, in the room the grid leaves above the dock.
 * "Da guardare", the tabs Per te / Film / Serie and the credit line, then the titles (1.4.2: up to 30, in a recycled
 * horizontal list that scrolls under the remote; about 5 fit on screen): the one with the focus (or the
 * last one that had it) is a wide 16:9 card with its scene, title, kind, year, genre, length, ratings and "Incluso in";
 * the others are posters with their title. Up from the dock comes here, Up again goes to the tabs, then to the top bar;
 * Down goes back to the dock. OK opens the title's page (WatchDetailActivity); a long OK offers Gia' visto, Non mi
 * interessa and Mi piace. Without the keys, with the row off, with no title for the services on, or with too little
 * room on screen, the row is not there and Home is as before.
 */
final class WatchRow {

    interface Host {
        /** Down from the row: back to the dock. */
        void onWatchDown();
        /** Up from the tabs: the top bar. */
        void onWatchUp();
        /** The row took the focus (the grid's glass and shelf hide). */
        void onWatchFocused();
        /** The row appeared or went (the shelf above the dock gives it the room). */
        void onWatchShown(boolean shown);
        /** The row needs the dock's place now (it just appeared): the host answers with {@link #follow}. */
        void onWatchMoved();
    }

    private static final int RT = 0xFFC8213A, IMDB = 0xFFE3B21B, TMDB = 0xFF0E7C86, AUDIENCE = 0xFF9A5A14;

    private final Activity activity;
    private final FrameLayout box;
    private final Host host;
    private final float density;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinearLayout root;
    /** 1.4.2: the titles, recycled; only the visible cards and the next ones are built and load pictures. */
    private final RecyclerView strip;
    private final CardAdapter adapter = new CardAdapter();
    /** A card to place (align) and one to focus once the strip has laid out its new sizes; -1 none. */
    private int alignPending = -1, focusPending = -1;
    /** The row opened a title's page: coming back from it keeps the place; anything else starts again at "Per te". */
    private boolean fromPage;
    /** 1.5.0: the tabs on Home today (WatchTabs.shown), in a row that scrolls with the remote. */
    private final LinearLayout tabStrip;
    private final List<TextView> tabs = new ArrayList<>();
    private List<Integer> order = new ArrayList<>(Collections.singletonList(WatchTabs.FOR_YOU));
    /** The Menu key's choice of each tab (WatchTabs.KIND_*). */
    private Map<Integer, Integer> kinds = new HashMap<>();
    private final TextView empty;
    private List<WatchTitle> list = Collections.emptyList();
    private Map<Integer, List<WatchTitle>> rows = new HashMap<>();
    private Set<String> services = Collections.emptySet();
    private int tab, current, cardH, room, width;
    private boolean shown, wanted, ratings = true;
    private String shownSignature = "";
    /** A background refresh that waited for the focus to leave the row. */
    private Runnable pending;

    WatchRow(Activity activity, FrameLayout gridBox, Host host) {
        this.activity = activity;
        this.box = gridBox;
        this.host = host;
        this.density = activity.getResources().getDisplayMetrics().density;
        tab = WatchFilter.FOR_YOU;

        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.BOTTOM);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.setPadding(dp(10), 0, dp(10), 0);
        root.setVisibility(View.GONE);

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setClipChildren(true);   // 1.5.0: the scrolling tabs stay between the title and the credit
        TextView title = text(19, R.string.font_medium, 0xFFFFFFFF);
        title.setText(R.string.watch_title);
        head.addView(title);
        View gap = new View(activity);
        head.addView(gap, new LinearLayout.LayoutParams(dp(22), 1));
        // 1.5.0: the tabs scroll sideways; the focused one is always in view (HorizontalScrollView follows the focus).
        HorizontalScrollView tabScroll = new HorizontalScrollView(activity);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        tabScroll.setFillViewport(false);
        // Clipped at its edges (the credit stays readable), with a fade that tells there are more tabs.
        tabScroll.setHorizontalFadingEdgeEnabled(true);
        tabScroll.setFadingEdgeLength(dp(36));
        tabStrip = new LinearLayout(activity);
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabStrip.setGravity(Gravity.CENTER_VERTICAL);
        tabScroll.addView(tabStrip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        scrollLp.setMarginEnd(dp(16));
        head.addView(tabScroll, scrollLp);
        buildTabs();
        TextView credit = text(10, R.string.font_regular, 0x8CFFFFFF);
        credit.setText(R.string.watch_credit_short);
        head.addView(credit);
        root.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout stage = new FrameLayout(activity);
        stage.setClipChildren(false);
        strip = new RecyclerView(activity);
        strip.setLayoutManager(new LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false) {
            @Override
            public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child,
                                                         @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
                return false;   // the row scrolls itself (align), keeping the focused card second from the left
            }
        });
        strip.setItemAnimator(null);   // a card that widens must not cross-fade
        strip.setHasFixedSize(true);
        strip.setOverScrollMode(View.OVER_SCROLL_NEVER);
        strip.setFocusable(false);
        strip.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        strip.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull Rect out, @NonNull View v, @NonNull RecyclerView parent,
                                       @NonNull RecyclerView.State state) {
                if (parent.getChildAdapterPosition(v) > 0) out.left = dp(WatchSpace.CARD_GAP_DP);
            }
        });
        // After a card widened or the list changed: place the focused card and focus a card that was not built yet.
        strip.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (focusPending >= 0) {
                RecyclerView.ViewHolder h = strip.findViewHolderForAdapterPosition(focusPending);
                if (h != null) {
                    focusPending = -1;
                    h.itemView.requestFocus();
                }
            }
            if (alignPending >= 0) {
                int i = alignPending;
                alignPending = -1;
                alignNow(i);
            }
        });
        strip.setAdapter(adapter);
        stage.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        empty = text(14, R.string.font_light, 0xB3FFFFFF);
        empty.setText(R.string.watch_nothing);
        empty.setVisibility(View.GONE);
        stage.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.topMargin = dp(12);
        root.addView(stage, sl);

        // 1.4.1: under the apps grid (index 0), so the apps always draw above the row and keep their clicks.
        box.addView(root, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.TOP));
        root.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> {
            if (pending != null && !root.hasFocus()) {
                Runnable r = pending;
                pending = null;
                r.run();
            }
        });
        styleTabs();
        WatchStore.setOnChange(this::reload);
    }

    boolean shown() {
        return shown;
    }

    /** Shown and not faded out by a scrolled grid: the focus may go there. */
    boolean usable() {
        return shown && root.getVisibility() == View.VISIBLE && root.getAlpha() > 0.5f;
    }

    /** Home is in front: read the list and the choices again (off the main thread), and refresh it if it is due. */
    void resume() {
        wanted = WatchPrefs.keysPresent() && WatchPrefs.on(activity);
        if (!wanted) {
            setShown(false);
            return;
        }
        // Back to Home: "Per te" from its first title again (1.4.2: even when the focus was left on a tab such as
        // Serie); back from a title's page the row stays where it was.
        boolean back = fromPage;
        fromPage = false;
        if (!keepsPlace(back, false)) restart();
        reload();
        WatchStore.refreshIfDue(activity);
    }

    /** The Home key: the row starts again at "Per te", first title (even if a title's page was left with Home). */
    void home() {
        boolean back = fromPage;
        fromPage = false;
        if (!keepsPlace(back, true)) restart();
    }

    /**
     * 1.4.2: whether Home keeps the row where it was: only back from a title's page with Back. Anything else (another
     * app, Settings, the screensaver, the Home key) starts again at "Per te", first title, whatever tab had the focus.
     */
    static boolean keepsPlace(boolean fromTitlePage, boolean homeKey) {
        return fromTitlePage && !homeKey;
    }

    /** "Per te", first title, scrolled to the start; the focus, if it was in the row, goes to that first card. */
    private void restart() {
        boolean focused = root.hasFocus();
        boolean other = tab != WatchFilter.FOR_YOU;
        if (focused && other) tabs.get(0).requestFocus();   // before the tab changes, so the cards rebuild off the focus
        tab = WatchFilter.FOR_YOU;
        if (other) {
            current = 0;
            shownSignature = "";   // the cards must change with the tab
            styleTabs();
            if (shown) bind();
        } else if (current != 0) {
            int old = current;
            current = 0;
            adapter.notifyItemChanged(old);
            adapter.notifyItemChanged(0);
        }
        scrollToStart();
        if (focused) strip.post(() -> focusCard(0));
    }

    private void scrollToStart() {
        strip.stopScroll();
        strip.scrollToPosition(0);
    }

    /** A refresh in the background: it waits while the row has the focus (the titles must not move under the user). */
    private void reload() {
        reload(false);
    }

    /** {@code now}: the user's own choice (Gia' visto, Non mi interessa), shown at once. */
    private void reload(boolean now) {
        if (!wanted) return;
        worker.execute(() -> {
            List<String> installed = WatchServices.installed(WatchServices.installedPackages(activity));
            WatchFilter.Choice choice = WatchPrefs.choice(activity, installed, WatchStore.refreshedAt(activity));
            List<WatchTitle> all = WatchStore.titles(activity);
            // 1.5.0: the tabs of today, each with its Menu choice; the remote ones from their stored lists.
            List<Integer> newOrder = WatchTabs.shown(WatchPrefs.tabOrder(activity), WatchPrefs.offTabs(activity),
                    java.time.LocalDate.now());
            Map<Integer, Integer> newKinds = new HashMap<>();
            Map<Integer, List<WatchTitle>> made = new HashMap<>();
            Map<String, WatchTitle> pool = WatchStore.pool(activity);
            StringBuilder sizes = new StringBuilder();
            for (int t : newOrder) {
                int kind = WatchPrefs.kind(activity, t);
                newKinds.put(t, kind);
                List<WatchTitle> r;
                if (WatchTabs.remote(t)) {
                    r = WatchTabs.row(t, WatchTabs.byKeys(WatchStore.tabList(activity, t).keys, pool), choice, kind);
                } else {
                    r = WatchFilter.row(WatchTabs.narrow(all, kind), t, choice);
                }
                made.put(t, r);
                sizes.append(' ').append(t).append('=').append(r.size());
            }
            Set<String> on = choice.services;
            android.util.Log.i("TvHome.Watch", "row: " + all.size() + " titles, tabs" + sizes + ", services " + on.size());
            handler.post(() -> {
                if (activity.isFinishing()) return;
                // Same titles, same services, same count: the cards on screen are already right.
                String sign = signature(newOrder, newKinds, made, on, WatchPrefs.count(activity));
                if (sign.equals(shownSignature) && !list.isEmpty()) return;
                Runnable apply = () -> {
                    shownSignature = sign;
                    rows = made;
                    services = on;
                    kinds = newKinds;
                    if (!newOrder.equals(order)) {
                        order = newOrder;
                        if (!order.contains(tab)) tab = WatchFilter.FOR_YOU;
                        buildTabs();
                    }
                    labelTabs();
                    bind();
                };
                // A tab still empty ("Caricamento...") with the focus on its name: its titles show as they arrive.
                boolean waiting = list.isEmpty() && anyTabFocused();
                if (!now && root.hasFocus() && !waiting) {
                    // 1.4.0 (Sony): rebuilt under the focus, the cards went and the focus fell on the apps grid.
                    pending = apply;
                    return;
                }
                pending = null;
                apply.run();
            });
        });
    }

    private static String signature(List<Integer> order, Map<Integer, Integer> kinds, Map<Integer, List<WatchTitle>> made,
                                    Set<String> on, int count) {
        StringBuilder b = new StringBuilder().append(count).append(on).append(order).append(kinds);
        for (int t : order) {
            b.append('|');
            List<WatchTitle> r = made.get(t);
            if (r != null) for (WatchTitle x : r) b.append(x.key()).append(x.ratingsAt).append(',');
            if (WatchTabs.remote(t) && WatchStore.tabLoading(t)) b.append("...");
        }
        return b.toString();
    }

    /**
     * The dock's visual top at rest (its band and a focused tile's zoom included) is {@code dockTop} pixels down the
     * box, the row {@code w} wide: the row sits at the bottom of that room, {@link WatchSpace#DOCK_GAP_DP} above it.
     * Too little room (a small screen, a theme with rows under the dock) and the row stays away.
     */
    void fit(int dockTop, int w) {
        boolean same = dockTop == room && w == width;
        room = dockTop;
        width = w;
        ViewGroup.LayoutParams lp = root.getLayoutParams();
        int h = WatchSpace.rowHeight(dockTop, density);
        if (lp.height != h) {
            lp.height = h;
            root.setLayoutParams(lp);
        }
        if (!same || list.isEmpty()) bind();
    }

    /**
     * The grid moved (scroll, focus zoom): the dock's visual top is now {@code dockNow} pixels down the box, or
     * {@link Integer#MIN_VALUE} when the dock is scrolled away. The row moves up with it and fades before the clock.
     */
    void follow(int dockNow) {
        if (root.getVisibility() == View.GONE) return;
        float shift = dockNow == Integer.MIN_VALUE ? -room : WatchSpace.shift(dockNow, room);
        int spare = root.getChildCount() > 0 ? root.getChildAt(0).getTop() : 0;
        float alpha = dockNow == Integer.MIN_VALUE ? 0f : WatchSpace.alpha(shift, spare, density);
        if (root.getTranslationY() != shift) root.setTranslationY(shift);
        if (root.getAlpha() != alpha) root.setAlpha(alpha);
        int vis = alpha > 0f ? View.VISIBLE : View.INVISIBLE;
        if (root.getVisibility() != vis) {
            if (vis != View.VISIBLE && root.hasFocus()) host.onWatchDown();
            root.setVisibility(vis);
        }
    }

    private void bind() {
        boolean any = false;
        for (List<WatchTitle> r : rows.values()) if (!r.isEmpty()) { any = true; break; }
        // The card height: what the room leaves under the tabs, and what the width allows for one wide card and the
        // posters that fit on screen (1.4.2: always ON_SCREEN, the rest scrolls); lower cards first, then no ratings
        // row, then no row (WatchSpace).
        WatchSpace.Plan plan = WatchSpace.plan(room, width, WatchSpace.ON_SCREEN, density,
                activity.getResources().getConfiguration().fontScale);
        cardH = plan.cardH;
        ratings = plan.ratings;
        setShown(wanted && any && plan.shown);
        if (!shown) return;
        List<WatchTitle> now = rows.get(tab);
        if (now == null) now = Collections.emptyList();
        boolean hadFocus = root.hasFocus() && !anyTabFocused();
        // Keep the focus inside the row while the cards change: else it falls on the apps grid, which scrolls.
        if (hadFocus) tabView(tab).requestFocus();
        boolean sameTitles = sameKeys(list, now);
        list = now;
        boolean loading = WatchTabs.remote(tab) && (WatchStore.tabLoading(tab) || WatchStore.tabMissing(activity, tab));
        empty.setText(loading ? R.string.watch_loading : R.string.watch_nothing);
        empty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        current = sameTitles ? Math.max(0, Math.min(current, list.size() - 1)) : 0;
        ViewGroup.LayoutParams sl = strip.getLayoutParams();
        if (sl.height != cardH) {
            sl.height = cardH;
            strip.setLayoutParams(sl);
        }
        adapter.notifyDataSetChanged();
        if (!sameTitles) scrollToStart();
        // The first scenes ahead (the next ones come as the focus moves: prefetchAround).
        for (int i = 0; i < Math.min(2, list.size()); i++) WatchImages.prefetch(activity, WatchImages.BACKDROP, list.get(i).backdrop);
        ViewGroup.LayoutParams el = empty.getLayoutParams();
        el.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        ((FrameLayout.LayoutParams) el).topMargin = cardH / 2 - dp(8);
        empty.setLayoutParams(el);
        if (hadFocus && !list.isEmpty()) strip.post(() -> focusCard(current));
        else if (hadFocus) tabView(tab).requestFocus();
    }

    private static boolean sameKeys(List<WatchTitle> a, List<WatchTitle> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!a.get(i).key().equals(b.get(i).key())) return false;
        return true;
    }

    private void setShown(boolean on) {
        if (shown == on && (root.getVisibility() == View.GONE) == !on) return;
        if (!on && root.hasFocus()) host.onWatchDown();
        shown = on;
        root.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) host.onWatchMoved();
        host.onWatchShown(on);
    }

    /** Up from the dock: the card that was last wide (or the tabs when the tab is empty). */
    void focusCards() {
        if (!usable()) return;
        if (list.isEmpty()) tabView(tab).requestFocus();
        else focusCard(current);
    }

    /** The card at {@code i}: focused when it is built; else the strip goes there first (rare: align keeps it near). */
    private void focusCard(int i) {
        if (list.isEmpty()) return;
        int k = Math.max(0, Math.min(i, list.size() - 1));
        RecyclerView.ViewHolder h = strip.findViewHolderForAdapterPosition(k);
        if (h != null) {
            h.itemView.requestFocus();
            return;
        }
        focusPending = k;
        strip.scrollToPosition(k);
    }

    /** Scrolls so card {@code i} is second from the left (first at the start; the end stops at the last card). */
    private void align(int i) {
        alignPending = i;
        strip.requestLayout();   // the global layout listener runs alignNow once the new widths are laid out
    }

    private void alignNow(int i) {
        RecyclerView.ViewHolder h = strip.findViewHolderForAdapterPosition(i);
        if (h == null) return;
        int poster = posterWidth(), wide = Math.round(cardH * 16f / 9f), gap = dp(WatchSpace.CARD_GAP_DP);
        int dx = h.itemView.getLeft() - WatchSpace.cardLeft(i, list.size(), poster, wide, gap, strip.getWidth());
        if (dx != 0) strip.smoothScrollBy(dx, 0);
    }

    private int posterWidth() {
        return Math.round(cardH * 2f / 3f);
    }

    private boolean anyTabFocused() {
        for (TextView t : tabs) if (t.isFocused()) return true;
        return false;
    }

    private void selectTab(int t) {
        tab = t;
        current = 0;
        bind();
        styleTabs();
        // 1.5.0: a tab with its own list downloads it the first time it is opened, then once a day (or a week).
        if (WatchTabs.remote(t)) WatchStore.refreshTabIfDue(activity, t);
    }

    private int indexOf(int t) {
        int i = order.indexOf(t);
        return Math.max(0, i);
    }

    private TextView tabView(int t) {
        return tabs.get(Math.min(indexOf(t), tabs.size() - 1));
    }

    /** One TextView a tab of {@link #order}; the focus, if it was on a tab, stays on the same tab (or Per te). */
    private void buildTabs() {
        int focused = -1;
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).isFocused()) focused = (int) tabs.get(i).getTag();
        tabStrip.removeAllViews();
        tabs.clear();
        for (int i = 0; i < order.size(); i++) {
            int id = order.get(i);
            TextView t = text(13, R.string.font_medium, 0xFFFFFFFF);
            t.setTag(id);
            t.setSingleLine(true);
            t.setPadding(dp(14), dp(5), dp(14), dp(5));
            t.setFocusable(true);
            t.setOnFocusChangeListener((v, f) -> {
                if (f) {
                    host.onWatchFocused();
                    if (tab != id) selectTab(id);
                }
                styleTabs();
            });
            t.setOnKeyListener((v, k, e) -> tabKey(order.indexOf(id), k, e));
            t.setOnClickListener(v -> focusCard(current));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            tabStrip.addView(t, lp);
            tabs.add(t);
        }
        labelTabs();
        styleTabs();
        if (focused >= 0) tabView(order.contains(focused) ? focused : WatchTabs.FOR_YOU).requestFocus();
    }

    /** A tab's name, with its Menu choice smaller after it when it is not Tutto: "Per te · Film". */
    private void labelTabs() {
        for (TextView t : tabs) {
            int id = (int) t.getTag();
            String name = tabName(activity, id);
            Integer k = kinds.get(id);
            int kind = k == null ? WatchTabs.KIND_ALL : k;
            if (!WatchTabs.hasKinds(id) || kind == WatchTabs.KIND_ALL) {
                t.setText(name);
                continue;
            }
            String extra = " · " + activity.getString(kind == WatchTabs.KIND_MOVIES ? R.string.watch_movies : R.string.watch_series);
            android.text.SpannableString s = new android.text.SpannableString(name + extra);
            s.setSpan(new android.text.style.RelativeSizeSpan(0.8f), name.length(), s.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            t.setText(s);
        }
    }

    /** "Per te", "I migliori del 2026" (the year of today: it changes by itself in January)... */
    static String tabName(android.content.Context c, int tab) {
        int year = java.time.LocalDate.now().getYear();
        switch (tab) {
            case WatchTabs.FOR_YOU: return c.getString(R.string.watch_for_you);
            case WatchTabs.MOVIES: return c.getString(R.string.watch_movies);
            case WatchTabs.SERIES: return c.getString(R.string.watch_series);
            case WatchTabs.NEW: return c.getString(R.string.watch_tab_new);
            case WatchTabs.BEST_YEAR: return c.getString(R.string.watch_tab_best_year, year);
            case WatchTabs.BEST_LAST_YEAR: return c.getString(R.string.watch_tab_best_year, year - 1);
            case WatchTabs.BEST_EVER: return c.getString(R.string.watch_tab_best_ever);
            case WatchTabs.AWARDS: return c.getString(R.string.watch_tab_awards);
            case WatchTabs.MINI: return c.getString(R.string.watch_tab_mini);
            case WatchTabs.GEMS: return c.getString(R.string.watch_tab_gems);
            case WatchTabs.SHORT: return c.getString(R.string.watch_tab_short);
            case WatchTabs.ITALIAN: return c.getString(R.string.watch_tab_italian);
            case WatchTabs.ANIME: return c.getString(R.string.watch_tab_anime);
            case WatchTabs.FAMILY: return c.getString(R.string.watch_tab_family);
            case WatchTabs.CHRISTMAS: return c.getString(R.string.watch_tab_christmas);
            case WatchTabs.HORROR: return c.getString(R.string.watch_tab_horror);
            default: return "";
        }
    }

    /** The Menu key: Tutto, Film, Serie in this tab (not in Film and Serie), remembered; the row changes at once. */
    private boolean cycleKind() {
        if (!WatchTabs.hasKinds(tab)) return true;
        Integer k = kinds.get(tab);
        int next = WatchTabs.nextKind(k == null ? WatchTabs.KIND_ALL : k);
        WatchPrefs.setKind(activity, tab, next);
        Map<Integer, Integer> copy = new HashMap<>(kinds);
        copy.put(tab, next);
        kinds = copy;
        labelTabs();
        // The name got longer ("Film di Natale · Film"): scroll so all of it is in view.
        TextView named = tabView(tab);
        named.post(() -> named.requestRectangleOnScreen(new Rect(0, 0, named.getWidth(), named.getHeight()), false));
        boolean onCard = root.hasFocus() && !anyTabFocused();
        if (onCard) tabView(tab).requestFocus();   // the cards change: the focus waits on the tab's name
        current = 0;
        reload(true);
        return true;
    }

    private void styleTabs() {
        int accent = Theme.color(activity);
        for (int i = 0; i < tabs.size(); i++) {
            TextView t = tabs.get(i);
            boolean sel = order.get(i) == tab, focus = t.isFocused();
            int fill = focus ? accent : sel ? 0xFFFFFFFF : 0x33FFFFFF;
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(fill);
            bg.setCornerRadius(dp(14));
            t.setBackground(bg);
            t.setTextColor(focus ? Theme.onColor(accent) : sel ? 0xFF111111 : 0xFFFFFFFF);
        }
    }

    private boolean tabKey(int index, int keyCode, KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (index > 0) tabs.get(index - 1).requestFocus();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (index >= 0 && index < tabs.size() - 1) tabs.get(index + 1).requestFocus();
                return true;
            case KeyEvent.KEYCODE_MENU:
                return cycleKind();
            case KeyEvent.KEYCODE_DPAD_UP:
                host.onWatchUp();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (list.isEmpty()) host.onWatchDown();
                else focusCard(current);
                return true;
            default:
                return false;
        }
    }

    private void onCardFocused(Card c, int i) {
        host.onWatchFocused();
        if (i != current) {
            RecyclerView.ViewHolder old = strip.findViewHolderForAdapterPosition(current);
            current = i;
            if (old instanceof Card) resize((Card) old, false);
        }
        resize(c, true);
        align(i);
        prefetchAround(i);
    }

    /** The scenes Left and Right may reach next. */
    private void prefetchAround(int i) {
        for (int k = i - 1; k <= i + 2; k++) {
            if (k >= 0 && k < list.size() && k != i) WatchImages.prefetch(activity, WatchImages.BACKDROP, list.get(k).backdrop);
        }
    }

    private void resize(Card c, boolean wide) {
        ViewGroup.LayoutParams lp = c.view.getLayoutParams();
        int w = c.width(wide);
        if (lp.width != w || lp.height != cardH) {
            lp.width = w;
            lp.height = cardH;
            c.view.setLayoutParams(lp);
        }
        c.show(wide);
    }

    private boolean cardKey(int i, int keyCode, KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (i > 0) focusCard(i - 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (i < list.size() - 1) focusCard(i + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                tabView(tab).requestFocus();
                return true;
            case KeyEvent.KEYCODE_MENU:
                return cycleKind();
            case KeyEvent.KEYCODE_DPAD_DOWN:
                host.onWatchDown();
                return true;
            default:
                return false;
        }
    }

    private void open(WatchTitle t) {
        fromPage = true;
        activity.startActivity(new Intent(activity, WatchDetailActivity.class)
                .putExtra(WatchDetailActivity.EXTRA_KEY, t.key()));
    }

    /** Long OK: Gia' visto, Non mi interessa, Mi piace. */
    private void menu(WatchTitle t) {
        String[] options = {activity.getString(R.string.watch_seen), activity.getString(R.string.watch_not_interested),
                activity.getString(R.string.watch_like), activity.getString(R.string.watch_cancel)};
        SyntaxDialog.show(activity, t.title, null, options, 3, choice -> {
            if (choice == 0) WatchPrefs.mark(activity, WatchPrefs.SEEN, t);
            else if (choice == 1) WatchPrefs.mark(activity, WatchPrefs.HIDDEN, t);
            else if (choice == 2) {
                WatchPrefs.mark(activity, WatchPrefs.LIKED, t);
                WatchStore.refreshNow(activity);
            }
            if (choice <= 1) reload(true);
        });
    }

    // ---- the cards ------------------------------------------------------------------------------------

    /** 1.4.2: the strip's adapter: one Card per visible title, rebound as the row scrolls. */
    private final class CardAdapter extends RecyclerView.Adapter<Card> {
        @NonNull
        @Override
        public Card onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Card();
        }

        @Override
        public void onBindViewHolder(@NonNull Card c, int position) {
            c.bind(list.get(position), position == current);
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        @Override
        public void onViewRecycled(@NonNull Card c) {
            c.image.setTag(R.id.watch_image_key, null);   // a late picture must not land on a reused card
            c.image.setImageDrawable(null);   // a recycled card keeps no picture in memory
        }
    }

    private final class Card extends RecyclerView.ViewHolder {
        final FrameLayout view;
        final ImageView image;
        final View scrim;
        final LinearLayout wideText, pills, inc;
        final TextView name, meta, posterTitle;
        WatchTitle t;

        Card() {
            super(new FrameLayout(activity));
            view = (FrameLayout) itemView;
            view.setLayoutParams(new RecyclerView.LayoutParams(0, 0));
            view.setFocusable(true);
            view.setClipToOutline(true);
            view.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(12));
                }
            });
            view.setBackgroundColor(0xFF1C1F24);
            image = new ImageView(activity);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            view.addView(image, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            scrim = new View(activity);
            view.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            wideText = new LinearLayout(activity);
            wideText.setOrientation(LinearLayout.VERTICAL);
            wideText.setPadding(dp(16), dp(14), dp(16), dp(12));
            name = text(20, R.string.font_medium, 0xFFFFFFFF);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            wideText.addView(name);
            meta = text(12, R.string.font_regular, 0xE6FFFFFF);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            meta.setPadding(0, dp(5), 0, 0);
            wideText.addView(meta);
            pills = new FitPills(activity);
            pills.setOrientation(LinearLayout.HORIZONTAL);
            pills.setPadding(0, dp(9), 0, 0);
            wideText.addView(pills);
            inc = new LinearLayout(activity);
            inc.setOrientation(LinearLayout.HORIZONTAL);
            inc.setGravity(Gravity.CENTER_VERTICAL);
            inc.setPadding(0, dp(9), 0, 0);
            wideText.addView(inc);
            view.addView(wideText, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

            posterTitle = text(13, R.string.font_medium, 0xFFFFFFFF);
            posterTitle.setMaxLines(2);
            posterTitle.setEllipsize(TextUtils.TruncateAt.END);
            posterTitle.setPadding(dp(10), 0, dp(10), dp(10));
            view.addView(posterTitle, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

            view.setOnFocusChangeListener((v, f) -> {
                int i = getBindingAdapterPosition();
                if (f && i != RecyclerView.NO_POSITION) onCardFocused(this, i);
                border(f);
            });
            view.setOnKeyListener((v, k, e) -> {
                int i = getBindingAdapterPosition();
                return i != RecyclerView.NO_POSITION && cardKey(i, k, e);
            });
            view.setOnClickListener(v -> {
                if (t != null) open(t);
            });
            view.setOnLongClickListener(v -> {
                if (t != null) menu(t);
                return true;
            });
        }

        /** This card now shows {@code title}, wide (the focused or last focused one) or as a poster. */
        void bind(WatchTitle title, boolean wide) {
            t = title;
            name.setText(t.title);
            meta.setText(metaLine(activity, t, false));
            pills.removeAllViews();
            if (t.rtCritic >= 0) pill(pills, activity.getString(R.string.watch_pill_rt, t.rtCritic), RT, 0xFFFFFFFF);
            if (t.imdbScore > 0) pill(pills, "IMDb " + WatchData.imdbText(t.imdbScore), IMDB, 0xFF1A1A1A);
            if (t.tmdbScore > 0) pill(pills, "TMDB " + t.tmdbScore + "%", TMDB, 0xFFFFFFFF);
            if (t.rtAudience >= 0) pill(pills, activity.getString(R.string.watch_pill_audience, t.rtAudience), AUDIENCE, 0xFFFFFFFF);
            pills.setVisibility(ratings && pills.getChildCount() > 0 ? View.VISIBLE : View.GONE);
            inc.removeAllViews();
            List<WatchServices.Service> in = WatchFilter.included(t, services);
            if (!in.isEmpty()) {
                TextView label = text(12, R.string.font_regular, 0xE6FFFFFF);
                label.setText(R.string.watch_included_in);
                inc.addView(label);
                for (int k = 0; k < Math.min(2, in.size()); k++) {
                    TextView s = text(12, R.string.font_medium, 0xFFFFFFFF);
                    s.setText(in.get(k).name);
                    s.setPadding(dp(8), dp(3), dp(8), dp(3));
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(0x8C363A40);
                    bg.setCornerRadius(dp(5));
                    s.setBackground(bg);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.setMarginStart(dp(7));
                    inc.addView(s, lp);
                }
            }
            inc.setVisibility(in.isEmpty() ? View.GONE : View.VISIBLE);
            posterTitle.setText(t.title);
            resize(this, wide);
        }

        int width(boolean wide) {
            return wide ? Math.round(cardH * 16f / 9f) : posterWidth();
        }

        void show(boolean wide) {
            if (t == null) return;
            wideText.setVisibility(wide ? View.VISIBLE : View.GONE);
            posterTitle.setVisibility(wide ? View.GONE : View.VISIBLE);
            GradientDrawable g = wide
                    ? new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xE6000000, 0x99000000, 0x10000000})
                    : new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0x22000000, 0xD9000000});
            scrim.setBackground(g);
            if (wide) WatchImages.load(image, WatchImages.BACKDROP, t.backdrop.isEmpty() ? t.poster : t.backdrop);
            else WatchImages.load(image, WatchImages.POSTER, t.poster);
            border(view.isFocused());
        }

        void border(boolean focused) {
            if (!focused) {
                view.setForeground(null);
                return;
            }
            GradientDrawable b = new GradientDrawable();
            b.setColor(Color.TRANSPARENT);
            b.setCornerRadius(dp(12));
            b.setStroke(dp(3), Theme.color(activity));
            view.setForeground(b);
        }
    }

    private void pill(LinearLayout row, String text, int fill, int ink) {
        TextView p = text(12, R.string.font_medium, ink);
        p.setText(text);
        p.setSingleLine(true);
        p.setPadding(dp(8), dp(3), dp(8), dp(3));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(dp(5));
        p.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(7));
        row.addView(p, lp);
    }

    /** A row of pills that drops the last ones that do not fit, instead of squeezing them onto two lines. */
    private static final class FitPills extends LinearLayout {
        FitPills(Activity a) {
            super(a);
            setOrientation(HORIZONTAL);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int max = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
            int used = 0;
            int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                v.setVisibility(VISIBLE);
                v.measure(free, free);
                LayoutParams lp = (LayoutParams) v.getLayoutParams();
                used += v.getMeasuredWidth() + lp.getMarginStart() + lp.getMarginEnd();
                if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED && used > max) v.setVisibility(GONE);
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    /** "Film · 2026 · Thriller · 2 h 04" (the page adds the other genres and the classification). */
    static String metaLine(Activity a, WatchTitle t, boolean full) {
        List<String> parts = new ArrayList<>();
        parts.add(a.getString(t.tv ? R.string.watch_kind_series : R.string.watch_kind_movie));
        if (!t.year.isEmpty()) parts.add(t.year);
        if (!t.genreNames.isEmpty()) {
            parts.add(full ? TextUtils.join(", ", t.genreNames.subList(0, Math.min(3, t.genreNames.size())))
                    : t.genreNames.get(0));
        }
        if (!t.lengthText().isEmpty()) parts.add(t.lengthText());
        if (full && !t.cert.isEmpty()) {
            parts.add(WatchFilter.forEveryone(t) && !t.cert.isEmpty() ? a.getString(R.string.watch_for_everyone) : t.cert);
        }
        return TextUtils.join(" · ", parts);
    }

    private TextView text(float sp, int font, int color) {
        TextView t = new TextView(activity);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        try {
            t.setTypeface(UiFont.get(activity, font));
        } catch (RuntimeException ignored) {
            // the system font is fine
        }
        t.setIncludeFontPadding(false);
        return t;
    }

    private int dp(float v) {
        return Math.round(v * density);
    }
}
