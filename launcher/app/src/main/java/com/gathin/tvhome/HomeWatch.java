package com.gathin.tvhome;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

/**
 * TV Liberata 1.1.9: the Home guardian for the phone app ("TV Liberata - Telefono") and the PC program. Before they
 * make TV Liberata the Home, they arm it; once they have seen the new Home working they confirm. Without the
 * confirmation in time (the phone lost, the Wi-Fi gone half-way, a reboot) the TV puts its own Home back by itself:
 * <pre>
 * am broadcast -f 0x20 -n com.gathin.tvhome.liberata/com.gathin.tvhome.HomeWatch -a com.gathin.tvhome.HOME_WATCH --ei secondi 150
 * am broadcast ... --ez conferma true     (the new Home works: nothing to undo)
 * am broadcast ... --ez stato true        (answers armato / confermato / ripristinata / spento)
 * </pre>
 * Putting the Home back: on Fire OS, FireHomeGuard leaves the accessibility services (and HomeRestore stops putting it
 * back), so Amazon's Home answers the Home key again; on Android TV, TV Liberata's "always" Home choice is cleared
 * (the original Home is switched off only after the confirmation, so it is still there). Only the adb shell can send
 * this (WRITE_SECURE_SETTINGS). The clock may be wrong at that moment: the deadline counts from the boot (elapsed).
 */
public final class HomeWatch extends BroadcastReceiver {

    private static final String TAG = "TvHome.HomeWatch";
    static final String ACTION = "com.gathin.tvhome.HOME_WATCH";
    private static final String PREFS = "home_watch", STATE = "state", DEADLINE = "deadline";
    static final String ARMED = "armato", CONFIRMED = "confermato", RESTORED = "ripristinata", OFF = "spento";
    static final int MIN_S = 30, MAX_S = 900;

    /** The seconds asked for, kept between 30 s and 15 min. Plain Java, tested. */
    static int clampSeconds(int s) {
        return Math.max(MIN_S, Math.min(MAX_S, s));
    }

    /** The accessibility list without this app's FireHomeGuard, either spelling; "" when nothing is left. Tested. */
    static String withoutGuard(String list, String pkg) {
        if (list == null || "null".equals(list)) return "";
        StringBuilder out = new StringBuilder();
        for (String s : list.split(":")) {
            String t = s.trim();
            if (t.isEmpty() || (t.startsWith(pkg + "/") && t.endsWith("FireHomeGuard"))) continue;
            if (out.length() > 0) out.append(':');
            out.append(t);
        }
        return out.toString();
    }

    static String state(Context c) {
        return prefs(c).getString(STATE, OFF);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        Context c = context.getApplicationContext();
        if (intent.getBooleanExtra("stato", false)) {
            setResultData(state(c));
        } else if (intent.getBooleanExtra("conferma", false)) {
            cancel(c);
            prefs(c).edit().putString(STATE, CONFIRMED).remove(DEADLINE).apply();
            Log.i(TAG, "Home confirmed");
            setResultData(CONFIRMED);
        } else if (intent.hasExtra("secondi")) {
            int s = clampSeconds(intent.getIntExtra("secondi", 150));
            long at = SystemClock.elapsedRealtime() + s * 1000L;
            prefs(c).edit().putString(STATE, ARMED).putLong(DEADLINE, at).apply();
            AlarmManager alarms = c.getSystemService(AlarmManager.class);
            // Android 12+ needs a permission for exact alarms: without it a few minutes late is still fine.
            if (android.os.Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, timeout(c));
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, timeout(c));
            }
            Log.i(TAG, "armed for " + s + " s");
            setResultData(ARMED + " " + s);
        } else {
            setResultData(state(c));
        }
    }

    /** After a boot: armed and never confirmed means the set-up did not finish, so the Home goes back. */
    static void onBoot(Context context) {
        Context c = context.getApplicationContext();
        if (ARMED.equals(state(c))) restore(c, "reboot before the confirmation");
    }

    /** The alarm: still armed when the time is up. */
    public static final class Timeout extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            Context c = context.getApplicationContext();
            if (ARMED.equals(state(c))) restore(c, "no confirmation in time");
        }
    }

    static void restore(Context c, String why) {
        try {
            if (Device.isFireOs()) {
                HomeRestore.wanted(c, false);   // or HomeRestore would put FireHomeGuard back at the next boot
                if (c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED) {
                    ContentResolver cr = c.getContentResolver();
                    String left = withoutGuard(Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
                            c.getPackageName());
                    if (left.isEmpty()) Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, null);
                    else Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, left);
                }
            } else {
                // The "always" choice made by set-home-activity belongs to this package: an app may clear its own.
                c.getPackageManager().clearPackagePreferredActivities(c.getPackageName());
            }
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ComponentName mine = home.resolveActivity(c.getPackageManager());
            if (mine == null || !c.getPackageName().equals(mine.getPackageName())) c.startActivity(home);
            Log.w(TAG, "Home put back: " + why);
        } catch (RuntimeException e) {
            Log.w(TAG, "Home not put back: " + e.getMessage());
        }
        prefs(c).edit().putString(STATE, RESTORED).remove(DEADLINE).apply();
    }

    private static void cancel(Context c) {
        c.getSystemService(AlarmManager.class).cancel(timeout(c));
    }

    private static PendingIntent timeout(Context c) {
        return PendingIntent.getBroadcast(c, 41, new Intent(c, Timeout.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
