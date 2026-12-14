package com.gathin.tvhome;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 1.5.0, Impostazioni > Da guardare > Schede: which tabs show on Home (all on at first) and their order (Su / Giu').
 * "Per te" is always first and always on. The seasonal tabs are listed too: they show only in their season.
 */
public final class SyntaxWatchTabsActivity extends Activity {

    private static final int TICK = 0, UP = 1, DOWN = 2;

    private LinearLayout box;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout outer = new FrameLayout(this);
        LinearLayout column = SyntaxUi.scrollPage(this, outer);
        column.setClipChildren(false);
        SyntaxUi.header(this, column, getString(R.string.watch_tabs), getString(R.string.watch_tabs_sub));
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        column.addView(box);
        TextView note = SyntaxUi.text(this, 13, R.string.font_light, SyntaxUi.MUTED);
        note.setText(R.string.watch_tabs_note);
        note.setPadding(0, SyntaxUi.dp(this, 14), 0, SyntaxUi.dp(this, 24));
        column.addView(note);
        setContentView(outer);
        fill(WatchTabs.FOR_YOU, TICK);
    }

    /** The list again, the focus on {@code focusTab}'s {@code which} button (it follows a tab that moved). */
    private void fill(int focusTab, int which) {
        box.removeAllViews();
        Set<Integer> off = WatchPrefs.offTabs(this);
        List<Integer> order = new ArrayList<>();
        order.add(WatchTabs.FOR_YOU);
        order.addAll(WatchTabs.order(WatchPrefs.tabOrder(this)));
        View focus = null;
        for (int i = 0; i < order.size(); i++) {
            int tab = order.get(i);
            LinearLayout row = SyntaxUi.chipRow(this);
            row.setPadding(0, 0, 0, SyntaxUi.dp(this, 8));
            String name = WatchRow.tabName(this, tab);
            TextView tick;
            if (tab == WatchTabs.FOR_YOU) {
                tick = SyntaxUi.chip(this, "✓ " + name + "  ·  " + getString(R.string.watch_tab_always));
                tick.setSelected(true);
            } else {
                boolean on = !off.contains(tab);
                tick = SyntaxUi.chip(this, (on ? "✓ " : "") + name);
                tick.setSelected(on);
                SyntaxUi.toggle(tick);
                tick.setOnClickListener(v -> {
                    WatchPrefs.toggleTab(this, tab);
                    fill(tab, TICK);
                });
            }
            tick.setMinWidth(SyntaxUi.dp(this, 300));
            SyntaxUi.addChip(row, tick);
            if (focusTab == tab && which == TICK) focus = tick;
            if (tab != WatchTabs.FOR_YOU) {
                boolean first = i == 1, last = i == order.size() - 1;
                TextView up = SyntaxUi.chip(this, getString(R.string.watch_tab_up));
                TextView down = SyntaxUi.chip(this, getString(R.string.watch_tab_down));
                up.setEnabled(!first);
                up.setAlpha(first ? 0.35f : 1f);
                up.setFocusable(!first);
                down.setEnabled(!last);
                down.setAlpha(last ? 0.35f : 1f);
                down.setFocusable(!last);
                up.setOnClickListener(v -> move(tab, -1, UP));
                down.setOnClickListener(v -> move(tab, 1, DOWN));
                SyntaxUi.addChip(row, up);
                SyntaxUi.addChip(row, down);
                if (focusTab == tab && which == UP) focus = first ? down : up;
                if (focusTab == tab && which == DOWN) focus = last ? up : down;
            }
            box.addView(row);
        }
        View f = focus;
        if (f != null) box.post(f::requestFocus);
    }

    private void move(int tab, int delta, int which) {
        WatchPrefs.setTabOrder(this, WatchTabs.move(WatchPrefs.tabOrder(this), tab, delta));
        fill(tab, which);
    }
}
