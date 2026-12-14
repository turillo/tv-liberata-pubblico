package com.gathin.tvhome;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 1.4.0, a title's page from "Da guardare" (OK on a title): its scene behind, darker on the left; the title, kind,
 * year, genres, length and classification; the ratings (Rotten Tomatoes critics and audience, IMDb, TMDB; text only,
 * never Rotten Tomatoes' logo); the Italian plot; "Apri in [servizio]" (one per installed service that includes it,
 * the first focused, in the main colour), "Trailer", "Mi piace", "Non mi interessa"; where it is (included, to rent).
 */
public final class WatchDetailActivity extends Activity {

    static final String EXTRA_KEY = "key";
    private static final int RT = 0xFFFF5A5F, AUDIENCE = 0xFFF5A623;

    private WatchTitle t;
    private float density;
    private TextView like;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        density = getResources().getDisplayMetrics().density;
        t = WatchStore.find(this, String.valueOf(getIntent().getStringExtra(EXTRA_KEY)));
        if (t == null) {
            finish();
            return;
        }
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0A0C10);
        ImageView scene = new ImageView(this);
        scene.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(scene, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        WatchImages.load(scene, WatchImages.BACKDROP, t.backdrop.isEmpty() ? t.poster : t.backdrop);
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFA0A0C10, 0xE60A0C10, 0x800A0C10, 0x200A0C10}));
        root.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View bottom = new View(this);
        bottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x000A0C10, 0xCC0A0C10}));
        root.addView(bottom, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220), Gravity.BOTTOM));

        int margin = ScreenMargin.x(this, ScreenMargin.percent(this));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        col.setPadding(dp(64) + margin, dp(40), dp(24), dp(40));
        int colWidth = Math.round(getResources().getDisplayMetrics().widthPixels * 0.58f);

        TextView title = text(40, R.string.font_medium, 0xFFFFFFFF);
        title.setText(t.title);
        title.setMaxLines(2);
        title.setMaxWidth(colWidth);
        title.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView meta = text(16, R.string.font_regular, 0xE6FFFFFF);
        meta.setText(WatchRow.metaLine(this, t, true));
        meta.setPadding(0, dp(10), 0, 0);
        col.addView(meta);

        LinearLayout ratings = new LinearLayout(this);
        ratings.setOrientation(LinearLayout.HORIZONTAL);
        ratings.setPadding(0, dp(18), 0, 0);
        if (t.rtCritic >= 0) rating(ratings, t.rtCritic + "%", getString(R.string.watch_rt_critics), RT);
        if (t.rtAudience >= 0) rating(ratings, t.rtAudience + "%", getString(R.string.watch_audience), AUDIENCE);
        if (t.imdbScore > 0) rating(ratings, WatchData.imdbText(t.imdbScore), "IMDB", 0xFFFFFFFF);
        if (t.tmdbScore > 0) rating(ratings, t.tmdbScore + "%", "TMDB", 0xFFFFFFFF);
        if (ratings.getChildCount() > 0) col.addView(ratings);

        if (!t.overview.isEmpty()) {
            TextView plot = text(16, R.string.font_light, 0xF2FFFFFF);
            plot.setText(t.overview);
            plot.setLineSpacing(dp(4), 1f);
            plot.setMaxLines(5);
            plot.setMaxWidth(colWidth);
            plot.setEllipsize(TextUtils.TruncateAt.END);
            plot.setPadding(0, dp(18), 0, 0);
            col.addView(plot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // The buttons: one "Apri in" per service on with its app installed that includes the title, then Trailer, Mi piace, Non mi interessa.
        Set<String> installedPkgs = WatchServices.installedPackages(this);
        Set<String> on = WatchPrefs.services(this, WatchServices.installed(installedPkgs));
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setClipChildren(false);
        buttons.setClipToPadding(false);
        buttons.setPadding(0, dp(24), 0, 0);
        View first = null;
        // 1.4.2: only where the app is here; a title only in services without their app gets no "Apri in" at all.
        for (String[] open : WatchFilter.openable(t, on, installedPkgs)) {
            WatchServices.Service s = WatchServices.byKey(open[0]);
            String pkg = open[1];
            TextView b = button("▶ " + getString(R.string.watch_open_in, s.name), true);
            b.setOnClickListener(v -> {
                if (!WatchOpen.openIn(this, pkg, t.title)) {
                    SyntaxDialog.message(this, s.name, getString(R.string.watch_open_failed));
                }
            });
            buttons.addView(b, buttonLp());
            if (first == null) first = b;
        }
        if (!t.trailer.isEmpty()) {
            TextView trailer = button(getString(R.string.watch_trailer), first == null);
            trailer.setOnClickListener(v -> playTrailer());
            buttons.addView(trailer, buttonLp());
            if (first == null) first = trailer;
        }
        like = button("", false);
        like.setOnClickListener(v -> toggleLike());
        buttons.addView(like, buttonLp());
        styleLike();
        TextView no = button(getString(R.string.watch_not_interested), false);
        no.setOnClickListener(v -> {
            WatchPrefs.mark(this, WatchPrefs.HIDDEN, t);
            finish();
        });
        buttons.addView(no, buttonLp());
        if (first == null) first = like;
        col.addView(buttons);

        String where = whereLine(on);
        if (!where.isEmpty()) {
            TextView w = text(14, R.string.font_regular, 0xB3FFFFFF);
            w.setText(where);
            w.setPadding(0, dp(18), 0, 0);
            col.addView(w);
        }
        // The column takes the width (the buttons may need it); the long texts stop at colWidth.
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView credit = text(11, R.string.font_regular, 0x80FFFFFF);
        credit.setText(R.string.watch_credit_page);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        cl.setMargins(0, 0, dp(32) + margin, dp(20));
        root.addView(credit, cl);

        setContentView(root);
        first.requestFocus();
    }

    /** "Disponibile su Netflix incluso · Prime Video noleggio". */
    private String whereLine(Set<String> on) {
        List<String> parts = new ArrayList<>();
        for (WatchServices.Service s : WatchServices.of(t.flatrate)) {
            parts.add(getString(R.string.watch_where_included, s.name));
        }
        List<Integer> rentOnly = new ArrayList<>(t.rent);
        rentOnly.removeAll(t.flatrate);
        for (WatchServices.Service s : WatchServices.of(rentOnly)) {
            if (WatchServices.of(t.flatrate).contains(s)) continue;
            parts.add(getString(R.string.watch_where_rent, s.name));
        }
        if (parts.isEmpty()) return "";
        return getString(R.string.watch_where, TextUtils.join(" · ", parts));
    }

    private void playTrailer() {
        String app = WatchOpen.trailerApp(getPackageManager());
        if (app != null && WatchOpen.trailer(this, app, t.trailer)) return;
        SyntaxDialog.show(this, getString(R.string.watch_trailer), getString(R.string.watch_no_youtube),
                new String[]{getString(R.string.watch_get_smarttube), getString(R.string.watch_cancel)}, 0, choice -> {
                    if (choice == 0) {
                        startActivity(new Intent(this, SyntaxCatalogActivity.class)
                                .putExtra(SyntaxCatalogActivity.EXTRA_FOCUS, "smarttube"));
                    }
                });
    }

    private void toggleLike() {
        if (WatchPrefs.set(this, WatchPrefs.LIKED).contains(t.key())) {
            WatchPrefs.remove(this, WatchPrefs.LIKED, t.key());
        } else {
            WatchPrefs.mark(this, WatchPrefs.LIKED, t);
            WatchStore.refreshNow(this);   // "Per te" gets titles like this one
        }
        styleLike();
    }

    private void styleLike() {
        boolean liked = WatchPrefs.set(this, WatchPrefs.LIKED).contains(t.key());
        like.setText(liked ? "♥ " + getString(R.string.watch_liked) : "♡ " + getString(R.string.watch_like));
    }

    private void rating(LinearLayout row, String value, String label, int color) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(20), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xB31C1F26);
        bg.setCornerRadius(dp(10));
        bg.setStroke(Math.max(1, dp(1)), 0x33FFFFFF);
        box.setBackground(bg);
        TextView v = text(28, R.string.font_medium, color);
        v.setText(value);
        box.addView(v);
        TextView l = text(11, R.string.font_regular, 0xB3FFFFFF);
        l.setText(label);
        l.setLetterSpacing(0.08f);
        l.setAllCaps(true);
        l.setPadding(0, dp(6), 0, 0);
        box.addView(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(12));
        row.addView(box, lp);
    }

    private TextView button(String label, boolean main) {
        TextView b = text(17, R.string.font_medium, 0xFFFFFFFF);
        b.setText(label);
        b.setSingleLine(true);
        b.setFocusable(true);
        b.setClickable(true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(22), dp(13), dp(22), dp(13));
        int accent = Theme.color(this);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, round(accent));
        bg.addState(new int[]{}, round(main ? Theme.withAlpha(accent, 0x66) : 0x4D2A2E36));
        b.setBackground(bg);
        b.setOnFocusChangeListener((v, f) -> {
            ((TextView) v).setTextColor(f ? Theme.onColor(accent) : 0xFFFFFFFF);
            v.animate().scaleX(f ? 1.05f : 1f).scaleY(f ? 1.05f : 1f).setDuration(120).start();
        });
        return b;
    }

    private GradientDrawable round(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(10));
        return d;
    }

    private LinearLayout.LayoutParams buttonLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(14));
        return lp;
    }

    private TextView text(float sp, int font, int color) {
        TextView v = new TextView(this);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        try {
            v.setTypeface(UiFont.get(this, font));
        } catch (RuntimeException ignored) {
            // the system font is fine
        }
        v.setIncludeFontPadding(false);
        return v;
    }

    private int dp(float v) {
        return Math.round(v * density);
    }
}
