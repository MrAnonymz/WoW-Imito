package com.winlator.wowmobile;
import com.winlator.BuildConfig;
import java.io.IOException;
import java.net.URL;
import org.json.JSONObject;
public final class AppUpdateSource {
    public static URL feed() throws IOException {
        return AppUpdateRelease.https("https://api.github.com/repos/MrAnonymz/WoW-Imito/releases/latest");
    }
    public static AppUpdateRelease parse(JSONObject json) throws IOException {
        return AppUpdateRelease.github(json,BuildConfig.APPLICATION_ID);
    }
}
