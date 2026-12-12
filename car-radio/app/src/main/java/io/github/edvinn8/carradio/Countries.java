package io.github.edvinn8.carradio;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;

/** The countries whose station lists the app can show, and which of them are turned on. */
final class Countries {
    static final class Country {
        final String code;
        final String name;

        Country(String code, String name) {
            this.code = code;
            this.name = name;
        }
    }

    /** In tab order. Codes are ISO 3166 as radio-browser.info uses them. */
    static final Country[] ALL = {
            new Country("RS", "Serbia"),
            new Country("HU", "Hungary"),
            new Country("GB", "UK"),
            new Country("HR", "Croatia"),
            new Country("BA", "Bosnia"),
            new Country("ME", "Montenegro"),
            new Country("MK", "N. Macedonia"),
            new Country("SI", "Slovenia"),
            new Country("RO", "Romania"),
            new Country("BG", "Bulgaria"),
            new Country("AT", "Austria"),
            new Country("DE", "Germany"),
            new Country("IT", "Italy"),
            new Country("GR", "Greece"),
            new Country("ES", "Spain"),
            new Country("FR", "France"),
            new Country("US", "USA"),
    };

    private static final String PREFS = "countries";
    private static final String KEY_ENABLED = "enabled";
    private static final String DEFAULT_ENABLED = "RS,HU,GB";

    private Countries() {}

    /** The countries turned on, in the order chosen in Settings (the order of the tabs). */
    static List<Country> enabled(Context context) {
        String saved = prefs(context).getString(KEY_ENABLED, DEFAULT_ENABLED);
        List<Country> list = new ArrayList<>();
        if (TextUtils.isEmpty(saved)) return list;
        for (String code : saved.split(",")) {
            Country c = find(code);
            if (c != null && !list.contains(c)) list.add(c);
        }
        return list;
    }

    /** All countries: the ones turned on first, in their order, then the rest. */
    static List<Country> allInOrder(Context context) {
        List<Country> list = enabled(context);
        for (Country c : ALL) if (!list.contains(c)) list.add(c);
        return list;
    }

    static boolean isEnabled(Context context, String code) {
        for (Country c : enabled(context)) if (c.code.equals(code)) return true;
        return false;
    }

    /** The countries to turn on, in tab order. */
    static void setEnabled(Context context, List<String> codes) {
        prefs(context).edit().putString(KEY_ENABLED, TextUtils.join(",", codes)).apply();
    }

    static Country find(String code) {
        for (Country c : ALL) if (c.code.equals(code)) return c;
        return null;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
