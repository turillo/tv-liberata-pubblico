package com.gathin.tvhome;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 1.4.0, Impostazioni > Da guardare: the row on or off, the services ("I miei abbonamenti": since 1.4.2 all of them,
 * on by default where the app is here), the genres (all ticked by default), the family mode, how many titles, the hidden and
 * seen titles to bring back, "Azzera Mi piace", and the credits TMDB's, MDBList's and JustWatch's terms ask for.
 */
public final class SyntaxWatchActivity extends Activity {

    /** TMDB's genre ids, films and series together, in the order of R.array.watch_genre_names. */
    static final int[] GENRES = {28, 12, 16, 35, 80, 99, 18, 10751, 14, 36, 27, 10402, 9648, 10749, 878, 53, 10752, 37,
            10759, 10765, 10762, 10764};

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView on, off, famOn, famOff, servicesNone;
    private final TextView[] counts = new TextView[WatchPrefs.COUNTS.length];
    private final List<TextView> serviceChips = new ArrayList<>();
    private final List<String> serviceKeys = new ArrayList<>();
    private final List<String> serviceNames = new ArrayList<>();
    private List<String> installed = new ArrayList<>();
    /** The services on when the page opened (set once the apps are known). */
    private Set<String> opened = new java.util.HashSet<>();
    private TextView[] genres;
    private LinearLayout servicesBox;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout outer = new FrameLayout(this);
        LinearLayout column = SyntaxUi.scrollPage(this, outer);
        column.setClipChildren(false);
        SyntaxUi.header(this, column, getString(R.string.watch_title), getString(R.string.watch_settings_sub));

        column.addView(SyntaxUi.label(this, getString(R.string.watch_title)));
        LinearLayout row = SyntaxUi.chipRow(this);
        on = SyntaxUi.chip(this, getString(R.string.syntax_on));
        off = SyntaxUi.chip(this, getString(R.string.syntax_off));
        on.setOnClickListener(v -> change(() -> WatchPrefs.setOn(this, true)));
        off.setOnClickListener(v -> change(() -> WatchPrefs.setOn(this, false)));
        SyntaxUi.addChip(row, on);
        SyntaxUi.addChip(row, off);
        SyntaxUi.group(getString(R.string.watch_title), on, off);
        row.addView(new View(this), new LinearLayout.LayoutParams(SyntaxUi.dp(this, 18), 1));
        TextView countLabel = SyntaxUi.text(this, 14, R.string.font_regular, SyntaxUi.MUTED);
        countLabel.setText(R.string.watch_count);
        countLabel.setPadding(0, 0, SyntaxUi.dp(this, 14), 0);
        row.addView(countLabel);
        for (int i = 0; i < counts.length; i++) {
            int n = WatchPrefs.COUNTS[i];
            counts[i] = SyntaxUi.chip(this, String.valueOf(n));
            counts[i].setOnClickListener(v -> change(() -> WatchPrefs.setCount(this, n)));
            SyntaxUi.addChip(row, counts[i]);
        }
        SyntaxUi.group(countLabel, counts);
        column.addView(row);

        column.addView(SyntaxUi.label(this, getString(R.string.watch_services)));
        servicesBox = new LinearLayout(this);
        servicesBox.setOrientation(LinearLayout.VERTICAL);
        servicesBox.setClipChildren(false);
        servicesBox.setClipToPadding(false);
        column.addView(servicesBox);
        servicesNone = SyntaxUi.text(this, 14, R.string.font_light, SyntaxUi.MUTED);
        servicesNone.setText(R.string.watch_services_none);
        servicesNone.setVisibility(View.GONE);
        column.addView(servicesNone);

        column.addView(SyntaxUi.label(this, getString(R.string.watch_genres)));
        String[] names = getResources().getStringArray(R.array.watch_genre_names);
        genres = new TextView[GENRES.length];
        LinearLayout genreRow = null;
        for (int i = 0; i < GENRES.length; i++) {
            if (i % 5 == 0) {   // 5 a row: the longest names fit in every style
                genreRow = SyntaxUi.chipRow(this);
                genreRow.setPadding(0, 0, 0, SyntaxUi.dp(this, 12));
                column.addView(genreRow);
            }
            String id = String.valueOf(GENRES[i]);
            genres[i] = SyntaxUi.chip(this, names[i]);
            genres[i].setOnClickListener(v -> change(() -> {
                if (WatchPrefs.set(this, WatchPrefs.OFF_GENRES).contains(id)) WatchPrefs.remove(this, WatchPrefs.OFF_GENRES, id);
                else WatchPrefs.add(this, WatchPrefs.OFF_GENRES, id);
            }));
            SyntaxUi.toggle(genres[i]);
            SyntaxUi.addChip(genreRow, genres[i]);
        }

        LinearLayout famRow = SyntaxUi.chipRow(this);
        famRow.setPadding(0, SyntaxUi.dp(this, 6), 0, 0);
        TextView famLabel = SyntaxUi.text(this, 14, R.string.font_regular, SyntaxUi.MUTED);
        famLabel.setText(R.string.watch_family);
        famLabel.setPadding(0, 0, SyntaxUi.dp(this, 14), 0);
        famRow.addView(famLabel);
        famOn = SyntaxUi.chip(this, getString(R.string.syntax_on));
        famOff = SyntaxUi.chip(this, getString(R.string.syntax_off));
        famOn.setOnClickListener(v -> change(() -> WatchPrefs.setFamily(this, true)));
        famOff.setOnClickListener(v -> change(() -> WatchPrefs.setFamily(this, false)));
        SyntaxUi.addChip(famRow, famOn);
        SyntaxUi.addChip(famRow, famOff);
        SyntaxUi.group(famLabel, famOn, famOff);
        famRow.addView(new View(this), new LinearLayout.LayoutParams(SyntaxUi.dp(this, 18), 1));
        // 1.5.0: which tabs, in which order.
        TextView tabsChip = SyntaxUi.chip(this, getString(R.string.watch_tabs));
        tabsChip.setOnClickListener(v -> startActivity(new android.content.Intent(this, SyntaxWatchTabsActivity.class)));
        SyntaxUi.addChip(famRow, tabsChip);
        TextView hidden = SyntaxUi.chip(this, getString(R.string.watch_hidden_titles));
        hidden.setOnClickListener(v -> showHidden());
        SyntaxUi.addChip(famRow, hidden);
        TextView reset = SyntaxUi.chip(this, getString(R.string.watch_reset_likes));
        reset.setOnClickListener(v -> resetLikes());
        SyntaxUi.addChip(famRow, reset);
        column.addView(famRow);
        TextView famNote = SyntaxUi.text(this, 13, R.string.font_light, SyntaxUi.MUTED);
        famNote.setText(R.string.watch_family_note);
        famNote.setPadding(0, SyntaxUi.dp(this, 8), 0, 0);
        column.addView(famNote);

        // The credits: TMDB's logo and words, JustWatch for where titles are, MDBList for the ratings.
        column.addView(SyntaxUi.label(this, getString(R.string.watch_credits)));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.tmdb_logo);
        logo.setAdjustViewBounds(true);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(SyntaxUi.dp(this, 164), SyntaxUi.dp(this, 22));
        column.addView(logo, ll);
        TextView credits = SyntaxUi.text(this, 13, R.string.font_light, SyntaxUi.MUTED);
        credits.setText(R.string.watch_credits_text);
        credits.setLineSpacing(SyntaxUi.dp(this, 3), 1f);
        credits.setPadding(0, SyntaxUi.dp(this, 10), 0, SyntaxUi.dp(this, 24));
        column.addView(credits);

        setContentView(outer);
        loadServices();
        refresh();
        on.requestFocus();
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        // 1.4.2: other services on: the list is asked for them (discover filters by the services on).
        if (!serviceChips.isEmpty() && !opened.equals(WatchPrefs.services(this, installed))) WatchStore.refreshNow(this);
        super.onDestroy();
    }

    /**
     * 1.4.2: every service of the table, app or not (5 a row); those without their app here say so in small type.
     * The installed ones are on until switched off, the others off until switched on (WatchPrefs.services).
     */
    private void loadServices() {
        worker.execute(() -> {
            List<String> here = WatchServices.installed(WatchServices.installedPackages(this));
            handler.post(() -> {
                if (isFinishing()) return;
                installed = here;
                opened = WatchPrefs.services(this, here);
                servicesBox.removeAllViews();
                serviceChips.clear();
                serviceKeys.clear();
                serviceNames.clear();
                LinearLayout line = null;
                for (WatchServices.Service s : WatchServices.selectable()) {
                    if (serviceChips.size() % 5 == 0) {
                        line = SyntaxUi.chipRow(this);
                        line.setPadding(0, 0, 0, SyntaxUi.dp(this, 12));
                        servicesBox.addView(line);
                    }
                    String key = s.key;
                    TextView chip = SyntaxUi.chip(this, s.name);
                    chip.setOnClickListener(v -> change(() -> WatchPrefs.toggleService(this, key, installed)));
                    SyntaxUi.toggle(chip);
                    SyntaxUi.addChip(line, chip);
                    serviceChips.add(chip);
                    serviceKeys.add(key);
                    serviceNames.add(here.contains(key) ? s.name : s.name + "\n" + getString(R.string.watch_no_app));
                }
                servicesNone.setVisibility(View.GONE);
                refresh();
            });
        });
    }

    private void change(Runnable save) {
        save.run();
        refresh();
    }

    private void refresh() {
        boolean isOn = WatchPrefs.on(this);
        on.setSelected(isOn);
        off.setSelected(!isOn);
        boolean fam = WatchPrefs.family(this);
        famOn.setSelected(fam);
        famOff.setSelected(!fam);
        int n = WatchPrefs.count(this);
        for (int i = 0; i < counts.length; i++) counts[i].setSelected(WatchPrefs.COUNTS[i] == n);
        Set<String> onServices = WatchPrefs.services(this, installed);
        for (int i = 0; i < serviceChips.size(); i++) {
            markService(serviceChips.get(i), serviceNames.get(i), onServices.contains(serviceKeys.get(i)));
        }
        Set<String> offGenres = WatchPrefs.set(this, WatchPrefs.OFF_GENRES);
        for (int i = 0; i < genres.length; i++) mark(genres[i], !offGenres.contains(String.valueOf(GENRES[i])));
    }

    /** A service chip: its name, and "app non installata" smaller on a second line when the app is not here. */
    private static void markService(TextView chip, String label, boolean on) {
        String text = (on ? "✓ " : "") + label;
        android.text.SpannableString span = new android.text.SpannableString(text);
        int cut = text.indexOf('\n');
        if (cut > 0) {
            span.setSpan(new android.text.style.RelativeSizeSpan(0.72f), cut, text.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            chip.setSingleLine(false);
            chip.setMaxLines(2);
            chip.setGravity(android.view.Gravity.CENTER);
        }
        chip.setText(span);
        chip.setSelected(on);
    }

    private static void mark(TextView chip, boolean on) {
        String label = chip.getText().toString().replaceFirst("^✓ ", "");
        chip.setText(on ? "✓ " + label : label);
        chip.setSelected(on);
    }

    /** "Titoli nascosti": the hidden and seen titles; picking one brings it back. */
    private void showHidden() {
        List<String> keys = new ArrayList<>(WatchPrefs.set(this, WatchPrefs.HIDDEN));
        keys.addAll(WatchPrefs.set(this, WatchPrefs.SEEN));
        if (keys.isEmpty()) {
            SyntaxDialog.message(this, getString(R.string.watch_hidden_titles), getString(R.string.watch_hidden_none));
            return;
        }
        List<String> names = new ArrayList<>();
        for (String k : keys) {
            String n = WatchPrefs.nameOf(this, k);
            names.add(n.isEmpty() ? k : n);
        }
        names.add(getString(R.string.watch_cancel));
        SyntaxDialog.show(this, getString(R.string.watch_hidden_titles), getString(R.string.watch_hidden_pick),
                names.toArray(new String[0]), names.size() - 1, choice -> {
                    if (choice < 0 || choice >= keys.size()) return;
                    WatchPrefs.remove(this, WatchPrefs.HIDDEN, keys.get(choice));
                    WatchPrefs.remove(this, WatchPrefs.SEEN, keys.get(choice));
                    WatchStore.refreshNow(this);
                    showHidden();
                });
    }

    private void resetLikes() {
        int n = WatchPrefs.set(this, WatchPrefs.LIKED).size();
        SyntaxDialog.show(this, getString(R.string.watch_reset_likes), getString(R.string.watch_reset_likes_ask, n),
                new String[]{getString(R.string.watch_reset_yes), getString(R.string.watch_cancel)}, 1, choice -> {
                    if (choice != 0) return;
                    WatchPrefs.put(this, WatchPrefs.LIKED, new java.util.HashSet<>());
                    WatchStore.refreshNow(this);
                });
    }

    /** The settings tile's line: "acceso · 4 abbonamenti", "spento". */
    static String status(Activity a, int services) {
        if (!WatchPrefs.keysPresent()) return a.getString(R.string.watch_status_nokeys);
        if (!WatchPrefs.on(a)) return a.getString(R.string.watch_status_off);
        return a.getResources().getQuantityString(R.plurals.watch_status_on, services, services);
    }
}
