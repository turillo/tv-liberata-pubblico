package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 1.1.5, the owner's tests only: a simulated date for the Christmas mode (season, countdown, the Natale tile).
 * Only the adb shell can send it (the receiver needs WRITE_SECURE_SETTINGS):
 * <pre>
 * am broadcast -f 0x20 -n com.gathin.tvhome.liberata/com.gathin.tvhome.XmasDate -a com.gathin.tvhome.XMAS_DATE --es data 2026-12-24
 * am broadcast -f 0x20 -n com.gathin.tvhome.liberata/com.gathin.tvhome.XmasDate -a com.gathin.tvhome.XMAS_DATE --ez reset true
 * </pre>
 * The answer says the date in use, whether the mode is on and the countdown line. Home shows it at its next return.
 */
public final class XmasDate extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        Context c = context.getApplicationContext();
        SyntaxSettings s = SyntaxPrefs.get(c);
        if (intent.getBooleanExtra("reset", false)) {
            s.setXmasTestDate(null);
        } else if (intent.getStringExtra("data") != null) {
            String d = intent.getStringExtra("data").trim();
            try {
                if (d.contains("T")) java.time.LocalDateTime.parse(d);
                else java.time.LocalDate.parse(d);
                s.setXmasTestDate(d);
            } catch (RuntimeException e) {
                setResultData("data non valida (aaaa-mm-gg oppure aaaa-mm-ggThh:mm): " + d);
                return;
            }
        }
        java.time.LocalDate today = s.xmasToday();
        // 1.2.0: the Christmas screensaver follows the simulated date at once (30/11, 1/12, 6/1, 7/1).
        XmasVideos.settingsNow(c);
        XmasVideos.tick(c, true);
        Advent advent = AdventPrefs.get(c);
        // 1.1.7, the owner's tests: --ez azzera true (a new calendar), --ei apri N (box N; 99: all open to the date),
        // --es passaggio comet|sleigh (it flies at Home's next return).
        if (intent.getBooleanExtra("azzera", false)) {
            c.getSharedPreferences("advent", Context.MODE_PRIVATE).edit().clear().apply();
            advent = AdventPrefs.get(c);
        }
        int open = intent.getIntExtra("apri", 0);
        if (open == 99) for (int day = 1; day <= Advent.unlocked(today); day++) advent.open(day, today);
        else if (open > 0) advent.open(open, today);
        String on = intent.getStringExtra("acceso");   // a gift's own switch on (it must be opened)
        if (on != null && advent.owns(on)) advent.setOn(on, true);
        // 1.3.0: --ez auguri true fetches auguri.json now (the answer shows the text kept until then: send it twice).
        if (intent.getBooleanExtra("auguri", false)) {
            c.getSharedPreferences("advent_greetings", Context.MODE_PRIVATE).edit().putLong("checked", 0).apply();
            AdventGreetings.refresh(c);
        }
        String passage = intent.getStringExtra("passaggio");
        if (Advent.COMET.equals(passage) || Advent.SLEIGH.equals(passage)) AdventGifts.passageNow = passage;
        setResultData("data " + s.xmasNow().withNano(0) + ", Avvento: " + Advent.unlocked(today) + " sbloccate, "
                + advent.waiting(today).size() + " da aprire"
                + (Advent.tileVisible(today) ? ", riquadro Avvento visibile" : ", riquadro Avvento nascosto") + (s.christmas() ? ", Natale attivo" : ", Natale spento")
                + (Christmas.tileVisible(today) ? ", riquadro visibile" : ", riquadro nascosto")
                + ", riga: " + ChristmasHome.lineFor(c, today)
                + ", screensaver di Natale: " + (XmasVideos.sceneOn(c) ? "attivo" : "spento")
                + " (" + android.provider.Settings.Secure.getString(c.getContentResolver(), "screensaver_components") + ")"
                + ", video: " + XmasVideos.local(c).size() + "/" + XmasVideos.list(c).size()
                + ", auguri: " + AdventGreetings.text(c));
    }
}
