package com.winlator.wowmobile;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Shared OFL fonts; no executable addon, duplicate per-client APK packages or game font replacement. */
public final class ImitoLanguageAssets {
    private ImitoLanguageAssets() {}
    public static void configure(Context context, File game, String addon) throws IOException {
        if (!"WoWImito".equals(addon) && !"ImitoLegacy".equals(addon)) throw new IOException("Unknown language target");
        install(context, game);
        String code=ImitoLanguage.selected(context);
        byte[] bytes;
        if ("en".equals(code)) bytes="-- English uses the original UI labels.\n".getBytes(StandardCharsets.UTF_8);
        else try (java.io.InputStream input=context.getAssets().open("wrathrt/localization/"+code+".lua")) {
            java.io.ByteArrayOutputStream output=new java.io.ByteArrayOutputStream();
            byte[] buffer=new byte[8192];
            for(int count;(count=input.read(buffer))!=-1;) {
                if(output.size()>2*1024*1024-count)throw new IOException("Language package too large");
                output.write(buffer,0,count);
            }
            bytes=output.toByteArray();
        }
        File root=game.getCanonicalFile();
        File target=new File(root,"Interface/AddOns/"+addon+"/Language.lua").getCanonicalFile();
        if(!target.toPath().startsWith(root.toPath()))throw new IOException("Unsafe language target");
        if(target.isFile() && target.length()==bytes.length && java.util.Arrays.equals(bytes,Files.readAllBytes(target.toPath())))return;
        File parent=target.getParentFile();
        if(!parent.isDirectory() && !parent.mkdirs())throw new IOException("Cannot prepare UI language");
        File temporary=File.createTempFile(".imito-language-",".tmp",parent);
        try {
            Files.write(temporary.toPath(),bytes);
            Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary.toPath()); }
    }
    public static void install(Context context, File game) throws IOException {
        if ("en".equals(ImitoLanguage.selected(context))) return;
        String stamp = context.getApplicationInfo().sourceDir;
        try { stamp += ":" + context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime; }
        catch (android.content.pm.PackageManager.NameNotFoundException impossible) { throw new IllegalStateException(impossible); }
        new TouchAddonInstaller(game, relative -> context.getAssets().open("wrathrt/localization/fonts/" + relative), "ImitoFonts")
                .install(new File(context.getCacheDir(), "verified-addons"), stamp);
    }
}
