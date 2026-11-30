package com.gathin.tvhome;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Impostazioni TV Liberata, Natale (1.1.5): the Christmas mode's master switch (on by itself from 1 December to
 * 6 January; turned off by hand it stays off until the end of those holidays) and, for Home, Neve, Lucine and
 * Conto alla rovescia (on by default) and the Christmas wallpapers' grid. Christmas on the screensaver stays off
 * (Features.XMAS_SCENES). Drawn in the chosen theme (SyntaxUi: toggles become switches, items or words).
 */
public final class SyntaxChristmasActivity extends Activity {

    private TextView master, wallpapers, status;
    private final Map<String, TextView> switches = new LinkedHashMap<>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout outer = new FrameLayout(this);
        LinearLayout column = SyntaxUi.scrollPage(this, outer);
        column.setClipChildren(false);
        SyntaxUi.header(this, column, getString(R.string.xmas_title), getString(R.string.xmas_intro));

        LinearLayout top = SyntaxUi.chipRow(this);
        master = SyntaxUi.chip(this, getString(R.string.xmas_mode));
        master.setOnClickListener(v -> {
            SyntaxSettings s = SyntaxPrefs.get(this);
            if (!s.setChristmas(!s.christmas())) {
                SyntaxDialog.message(this, getString(R.string.xmas_title), getString(R.string.xmas_not_yet));
            }
            refresh();
        });
        SyntaxUi.addChip(top, master);
        SyntaxUi.toggle(master);
        column.addView(top);

        column.addView(SyntaxUi.label(this, getString(R.string.xmas_home)));
        LinearLayout home = SyntaxUi.chipRow(this);
        toggle(home, SyntaxSettings.XMAS_SNOW_HOME, R.string.xmas_snow_home);
        toggle(home, SyntaxSettings.XMAS_DOCK, R.string.xmas_dock);
        toggle(home, SyntaxSettings.XMAS_COUNTDOWN, R.string.xmas_countdown);
        column.addView(home);

        LinearLayout pics = SyntaxUi.chipRow(this);
        pics.setPadding(0, SyntaxUi.dp(this, 12), 0, 0);
        // Its own grid: photos (attive, preferite, elimina), interval, sources, "Scarica ora", "Usa nella Home".
        wallpapers = SyntaxUi.chip(this, getString(R.string.xmas_wallpapers) + "  ›");
        wallpapers.setOnClickListener(v -> startActivity(new android.content.Intent(this, SyntaxWallpaperActivity.class)
                .putExtra(SyntaxWallpaperActivity.EXTRA_XMAS, true)));
        SyntaxUi.addChip(pics, wallpapers);
        column.addView(pics);

        status = SyntaxUi.text(this, 15, R.string.font_light, SyntaxUi.MUTED);
        status.setPadding(0, SyntaxUi.dp(this, 22), 0, 0);
        column.addView(status);

        setContentView(outer);
        refresh();
        master.requestFocus();
    }

    private void toggle(LinearLayout row, String key, int label) {
        TextView chip = SyntaxUi.chip(this, getString(label));
        chip.setOnClickListener(v -> {
            SyntaxSettings s = SyntaxPrefs.get(this);
            s.setXmasSwitch(key, !s.xmasSwitch(key));
            refresh();
        });
        chip.setTag(label);
        switches.put(key, chip);
        SyntaxUi.addChip(row, chip);
        SyntaxUi.toggle(chip);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();   // back from the Christmas wallpapers' grid
    }

    private void refresh() {
        SyntaxSettings s = SyntaxPrefs.get(this);
        boolean on = s.christmas();
        java.time.LocalDate today = s.xmasToday();
        master.setSelected(on);
        master.setText((on ? "✓ " : "") + getString(R.string.xmas_mode));
        for (Map.Entry<String, TextView> e : switches.entrySet()) {
            boolean v = s.xmasSwitch(e.getKey());
            e.getValue().setSelected(v);
            e.getValue().setText((v ? "✓ " : "") + getString((Integer) e.getValue().getTag()));
            e.getValue().setAlpha(on ? 1f : 0.55f);   // still editable: they wait for the master
        }
        wallpapers.setAlpha(on ? 1f : 0.55f);
        if (!Christmas.inSeason(today)) status.setText(R.string.xmas_status_wait);
        else status.setText(on ? getString(R.string.xmas_status_on, ChristmasHome.lineFor(this, today))
                : getString(R.string.xmas_status_off));
    }
}
