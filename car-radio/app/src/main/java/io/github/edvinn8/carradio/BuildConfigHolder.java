package io.github.edvinn8.carradio;

import android.content.Context;
import android.content.pm.PackageManager;

/** The app's version name, read from the installed package. */
final class BuildConfigHolder {
    private BuildConfigHolder() {}

    static String versionName(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }
}
