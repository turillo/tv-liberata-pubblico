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

    private TextView master, wallpapers, status, dream, dreamStatus;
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

        // 1.2.0: the Christmas screensaver, its own switch (on by default, also with the mode off).
        column.addView(SyntaxUi.label(this, getString(R.string.xmas_dream_label)));
        LinearLayout dreamRow = SyntaxUi.chipRow(this);
        dream = SyntaxUi.chip(this, getString(R.string.xmas_dream));
        dream.setOnClickListener(v -> {
            SyntaxSettings s = SyntaxPrefs.get(this);
            s.setXmasDreamOn(!s.xmasDreamOn());
            XmasVideos.settingsNow(this);   // off: the saved screensaver goes back at once
            XmasVideos.tick(this, true);
            refresh();
        });
        SyntaxUi.addChip(dreamRow, dream);
        SyntaxUi.toggle(dream);
        column.addView(dreamRow);
        dreamStatus = SyntaxUi.text(this, 14, R.string.font_light, SyntaxUi.MUTED);
        dreamStatus.setPadding(0, SyntaxUi.dp(this, 8), 0, SyntaxUi.dp(this, 6));
        column.addView(dreamStatus);

        column.addView(SyntaxUi.label(this, getString(R.string.xmas_home)));
        LinearLayout home = SyntaxUi.chipRow(this);
        toggle(home, SyntaxSettings.XMAS_SNOW_HOME, R.string.xmas_snow_home);
        toggle(home, SyntaxSettings.XMAS_DOCK, R.string.xmas_dock);
        toggle(home, SyntaxSettings.XMAS_COUNTDOWN, R.string.xmas_countdown);
        column.addView(home);

        // 1.1.7: the Advent gifts that change Home, each once unlocked (nothing shows before).
        Advent advent = AdventPrefs.get(this);
        LinearLayout gifts = SyntaxUi.chipRow(this);
        giftToggle(gifts, advent, Advent.CRYSTALS, R.string.advent_crystals);
        giftToggle(gifts, advent, Advent.GARLAND, R.string.advent_garland);
        giftToggle(gifts, advent, Advent.HAT, R.string.advent_hat);
        giftToggle(gifts, advent, Advent.PHRASE, R.string.advent_phrase);
        if (advent.owns(Advent.COMET) || advent.owns(Advent.SLEIGH)) {
            TextView sky = SyntaxUi.chip(this, getString(R.string.advent_passages));
            sky.setOnClickListener(v -> {
                Advent a = AdventPrefs.get(this);
                a.setChoice(Advent.PASSAGES, a.choice(Advent.PASSAGES, 1) == 1 ? 0 : 1);
                refresh();
            });
            sky.setTag(R.string.advent_passages);
            passages = sky;
            SyntaxUi.addChip(gifts, sky);
            SyntaxUi.toggle(sky);
        }
        if (gifts.getChildCount() > 0) {
            gifts.setPadding(0, SyntaxUi.dp(this, 12), 0, 0);
            column.addView(gifts);
        }
        if (advent.owns(Advent.SNOW_AMOUNT)) {
            column.addView(choiceRow(advent, Advent.SNOW_AMOUNT, R.string.advent_snow_amount,
                    getResources().getStringArray(R.array.advent_snow_names), Advent.SNOW_NORMAL));
        }
        if (advent.owns(Advent.LIGHT_COLORS)) {
            column.addView(choiceRow(advent, Advent.LIGHT_COLORS, R.string.advent_lights,
                    getResources().getStringArray(R.array.advent_light_names), Advent.LIGHTS_WARM));
        }

        LinearLayout pics = SyntaxUi.chipRow(this);
        pics.setPadding(0, SyntaxUi.dp(this, 12), 0, 0);
        // Its own grid: photos (attive, preferite, elimina), interval, sources, "Scarica ora", "Usa nella Home".
        wallpapers = SyntaxUi.chip(this, getString(R.string.xmas_wallpapers) + "  ›");
        wallpapers.setOnClickListener(v -> startActivity(new android.content.Intent(this, SyntaxWallpaperActivity.class)
                .putExtra(SyntaxWallpaperActivity.EXTRA_XMAS, true)));
        SyntaxUi.addChip(pics, wallpapers);
        if (Advent.calendarOpen(SyntaxPrefs.get(this).xmasToday())) {
            TextView calendar = SyntaxUi.chip(this, getString(R.string.advent_calendar) + "  ›");
            calendar.setOnClickListener(v -> AdventHome.openCalendar(this));
            SyntaxUi.addChip(pics, calendar);
        }
        column.addView(pics);

        status = SyntaxUi.text(this, 15, R.string.font_light, SyntaxUi.MUTED);
        status.setPadding(0, SyntaxUi.dp(this, 22), 0, 0);
        column.addView(status);

        setContentView(outer);
        refresh();
        master.requestFocus();
    }

    private TextView passages;
    private final Map<String, TextView> giftSwitches = new LinkedHashMap<>();
    private final Map<String, TextView[]> choices = new LinkedHashMap<>();

    /** An Advent gift's switch (on once opened, unless "Più tardi"); only when the TV has it. */
    private void giftToggle(LinearLayout row, Advent advent, String key, int label) {
        if (!advent.owns(key)) return;
        TextView chip = SyntaxUi.chip(this, getString(label));
        chip.setOnClickListener(v -> {
            Advent a = AdventPrefs.get(this);
            a.setOn(key, !a.on(key));
            refresh();
        });
        chip.setTag(label);
        giftSwitches.put(key, chip);
        SyntaxUi.addChip(row, chip);
        SyntaxUi.toggle(chip);
    }

    /** One choice of an Advent gift (snow amount, lights' colours): a label and one button per option. */
    private LinearLayout choiceRow(Advent advent, String key, int label, String[] names, int fallback) {
        LinearLayout row = SyntaxUi.chipRow(this);
        row.setPadding(0, SyntaxUi.dp(this, 12), 0, 0);
        TextView l = SyntaxUi.text(this, 15, R.string.font_regular, SyntaxUi.MUTED);
        l.setText(label);
        l.setPadding(0, 0, SyntaxUi.dp(this, 12), 0);
        row.addView(l);
        TextView[] chips = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            int value = i;
            chips[i] = SyntaxUi.chip(this, names[i]);
            chips[i].setOnClickListener(v -> {
                Advent a = AdventPrefs.get(this);
                a.setOn(key, true);
                a.setChoice(key, value);
                refresh();
            });
            SyntaxUi.addChip(row, chips[i]);
        }
        SyntaxUi.group(l, chips);
        choices.put(key, chips);
        return row;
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
        Advent advent = AdventPrefs.get(this);
        for (Map.Entry<String, TextView> e : giftSwitches.entrySet()) {
            boolean v = advent.on(e.getKey());
            e.getValue().setSelected(v);
            e.getValue().setText((v ? "✓ " : "") + getString((Integer) e.getValue().getTag()));
        }
        if (passages != null) {
            boolean v = advent.choice(Advent.PASSAGES, 1) == 1;
            passages.setSelected(v);
            passages.setText((v ? "✓ " : "") + getString(R.string.advent_passages));
        }
        for (Map.Entry<String, TextView[]> e : choices.entrySet()) {
            int fallback = Advent.SNOW_AMOUNT.equals(e.getKey()) ? Advent.SNOW_NORMAL : Advent.LIGHTS_WARM;
            int chosen = advent.on(e.getKey()) ? advent.choice(e.getKey(), fallback) : fallback;
            for (int i = 0; i < e.getValue().length; i++) e.getValue()[i].setSelected(i == chosen);
        }
        boolean d = s.xmasDreamOn();
        dream.setSelected(d);
        dream.setText((d ? "✓ " : "") + getString(R.string.xmas_dream));
        String line = !Christmas.inSeason(today) ? getString(R.string.xmas_dream_wait)
                : d ? getString(R.string.xmas_dream_on) : getString(R.string.xmas_dream_off);
        String videos = XmasVideos.status(this);
        if (d && !videos.isEmpty()) line += "\n" + videos;
        dreamStatus.setText(line + "\n" + getString(R.string.xmas_dream_credits));
        if (!Christmas.inSeason(today)) status.setText(R.string.xmas_status_wait);
        else status.setText(on ? getString(R.string.xmas_status_on, ChristmasHome.lineFor(this, today))
                : getString(R.string.xmas_status_off));
    }
}
