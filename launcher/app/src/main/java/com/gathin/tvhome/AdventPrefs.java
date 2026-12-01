package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

/** The Advent calendar's state on this TV (SharedPreferences "advent"): boxes opened, gifts owned, their switches. */
final class AdventPrefs {

    private AdventPrefs() {
    }

    static Advent get(Context c) {
        SharedPreferences p = c.getApplicationContext().getSharedPreferences("advent", Context.MODE_PRIVATE);
        return new Advent(new SyntaxSettings.Store() {
            @Override
            public String get(String key) {
                return p.getString(key, null);
            }

            @Override
            public void put(String key, String value) {
                p.edit().putString(key, value).apply();
            }
        });
    }
}
