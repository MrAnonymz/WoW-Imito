package com.winlator.wowmobile;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import androidx.preference.PreferenceManager;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** App-owned labels only. Never changes game locale, identifiers or player text. */
public final class ImitoLanguage {
    public static final String PREF = "imito_language";
    public static final String[] CODES = {"en", "de", "cs", "pl", "ru", "it", "zh-CN", "ja", "tr", "ar", "es"};
    public static final String[] NAMES = {"English", "Deutsch", "Čeština", "Polski", "Русский", "Italiano", "简体中文", "日本語", "Türkçe", "العربية", "Español"};
    private static final Map<String, ImitoTextCatalog> catalogs = new HashMap<>();
    private static volatile String sessionLanguage;
    private ImitoLanguage() {}

    public static String checked(String code) {
        for (String allowed : CODES) if (allowed.equals(code)) return code;
        return "en";
    }
    public static String selected(Context context) {
        String currentSession = sessionLanguage;
        if (currentSession != null) return currentSession;
        try { return checked(PreferenceManager.getDefaultSharedPreferences(context).getString(PREF, "en")); }
        catch (ClassCastException invalid) { return "en"; }
    }
    /** A retained runtime process cannot reread the launcher's cached preferences.
     * Its explicit launch language is process-local; never write stale preferences
     * back over the main launcher's graphics, input or account choices. */
    public static void useSessionLanguage(String code) {
        sessionLanguage = code == null ? null : checked(code);
    }
    public static void select(Context context, String code) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString(PREF, checked(code)).apply();
    }
    public static int index(Context context) {
        String code = selected(context);
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return i;
        return 0;
    }
    public static Context context(Context base) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(Locale.forLanguageTag(selected(base)));
        // Keep controller/game coordinates and the familiar launcher layout.
        // Arabic text itself retains Android's native shaping and BiDi handling.
        config.setLayoutDirection(Locale.ENGLISH);
        return base.createConfigurationContext(config);
    }
    private static synchronized ImitoTextCatalog catalog(Context context, String code) {
        ImitoTextCatalog found = catalogs.get(code);
        if (found != null) return found;
        Map<String,String> values=new HashMap<>();
        try (InputStream input = context.getAssets().open("wrathrt/localization/" + code + ".json")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = input.read(buffer)) != -1;) {
                if (bytes.size() > 2 * 1024 * 1024 - n) throw new java.io.IOException("Language catalog too large");
                bytes.write(buffer, 0, n);
            }
            JSONObject json = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            for(java.util.Iterator<String> keys=json.keys();keys.hasNext();) {
                String key=keys.next();values.put(key,json.getString(key));
            }
        } catch (java.io.IOException | org.json.JSONException invalid) {
            android.util.Log.w("ImitoLanguage", "Language catalog unavailable; keeping English labels");
        }
        found=new ImitoTextCatalog(values);
        catalogs.put(code, found);
        return found;
    }
    public static CharSequence text(Context context, CharSequence english) {
        if (english == null) return "";
        String code = selected(context);
        if ("en".equals(code)) return english;
        String result=catalog(context,code).render(english.toString());
        return result.equals(english.toString())?english:result;
    }
    public static String label(Context context, String english) { return text(context, english).toString(); }
    public static String format(Context context, String english, Object... args) {
        return String.format(Locale.ROOT, label(context, english), args);
    }
    public static CharSequence[] items(Context context, CharSequence[] english) {
        CharSequence[] result = new CharSequence[english.length];
        for (int i = 0; i < english.length; i++) result[i] = text(context, english[i]);
        return result;
    }
    public static void set(TextView view, CharSequence english) {
        view.setText(view instanceof EditText ? english : text(view.getContext(), english));
        font(view);
    }
    public static void set(TextView view, int resource) {
        set(view,view.getContext().getText(resource));
    }
    public static void font(TextView view) {
        if (!"en".equals(selected(view.getContext())) && !(view instanceof EditText)) {
            Typeface previous = view.getTypeface();
            view.setTypeface(Typeface.DEFAULT, previous == null ? Typeface.NORMAL : previous.getStyle());
            view.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        }
    }
    public static void fonts(View view) {
        if (view instanceof TextView) font((TextView)view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i = 0; i < group.getChildCount(); i++) fonts(group.getChildAt(i));
        }
    }
    public static String addonConfig(Context context, String table) {
        if (!"WoWImito.Display".equals(table) && !"ImitoLegacy.Display".equals(table))
            throw new IllegalArgumentException("Unknown owned addon table");
        return table + ".language = \"" + selected(context) + "\"\n";
    }
}
