package com.winlator.wowmobile;

import android.content.Context;

/** Private launcher selection; credentials stay in the separate WrathRT vault. */
public final class WrathRTRealmSettings {
    private WrathRTRealmSettings() {}
    private static android.content.SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("public_realm", Context.MODE_PRIVATE);
    }
    private static String folderKey(Context context) {
        String path=androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                .getString(WowMobileActivity.PREF_GAME_FOLDER, "");
        return pathKey(path);
    }
    private static String pathKey(String path) {
        if(path.isEmpty())return "unselected";
        try{path=new java.io.File(path).getCanonicalPath();}catch(java.io.IOException ignored){}
        return "client:"+path;
    }
    /** Bind the legacy global address once, before the first client switch. */
    public static void migrate(Context context) {
        android.content.SharedPreferences prefs=preferences(context);
        if(prefs.getBoolean("folder_realms",false))return;
        android.content.SharedPreferences.Editor edit=prefs.edit().putBoolean("folder_realms",true);
        if(prefs.contains("host"))edit.putString(folderKey(context),prefs.getString("host",WrathRTRealm.DEFAULT)).remove("host");
        edit.commit();
    }
    public static boolean hasSelection(Context context) {
        migrate(context);return preferences(context).contains(folderKey(context));
    }
    public static String forFolder(Context context,java.io.File root) {
        migrate(context);return preferences(context).getString(pathKey(root.getPath()),"");
    }
    public static boolean saveForFolder(Context context,java.io.File root,String host) {
        migrate(context);return preferences(context).edit().putString(pathKey(root.getPath()),WrathRTRealm.normalize(host)).commit();
    }
    public static String selected(Context context) {
        if (context == null) return WrathRTRealm.DEFAULT;
        migrate(context);
        String host=preferences(context).getString(folderKey(context),"");
        if(host.isEmpty()) {
            String path=androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                    .getString(WowMobileActivity.PREF_GAME_FOLDER, "");
            if(!path.isEmpty())host=ClientRealmFile.read(new java.io.File(path));
        }
        try{return WrathRTRealm.normalize(host.isEmpty()?WrathRTRealm.DEFAULT:host);}
        catch(IllegalArgumentException invalid){return WrathRTRealm.DEFAULT;}
    }
    public static boolean save(Context context, String host) {
        migrate(context);
        return preferences(context).edit().putString(folderKey(context),WrathRTRealm.normalize(host)).commit();
    }
}
