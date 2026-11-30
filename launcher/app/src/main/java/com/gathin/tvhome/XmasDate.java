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
                java.time.LocalDate.parse(d);
                s.setXmasTestDate(d);
            } catch (RuntimeException e) {
                setResultData("data non valida (aaaa-mm-gg): " + d);
                return;
            }
        }
        java.time.LocalDate today = s.xmasToday();
        setResultData("data " + today + (s.christmas() ? ", Natale attivo" : ", Natale spento")
                + (Christmas.tileVisible(today) ? ", riquadro visibile" : ", riquadro nascosto")
                + ", riga: " + ChristmasHome.lineFor(c, today));
    }
}
