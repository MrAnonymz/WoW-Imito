package com.winlator.wowmobile;
import java.io.File;
/** Only fixed client-family labels; never sends a path, realm or account. */
public final class GameClientIdentity {
    private static final String VANILLA_1121 = "WoW Vanilla 1.12.1";
    private static final String VANILLA_1122 = "WoW Vanilla 1.12.2";
    private static final String TBC = "The Burning Crusade 2.4.3";

    static String vanillaLabel(WowClientVersion version) {
        return version.patch == 2 ? VANILLA_1122 : VANILLA_1121;
    }

    static boolean legacy(String kind) {
        return VANILLA_1121.equals(kind) || VANILLA_1122.equals(kind) || TBC.equals(kind);
    }

    public static String detect(File root) {
        if(root==null)return "Unavailable";
        File[] files=root.listFiles();if(files==null)return "Unavailable";
        boolean coa=false,rebuffed=false,epoch=false;
        for(File f:files)if(f.isFile()) {
            String n=f.getName();
            coa|=n.equalsIgnoreCase("Ascension.exe");
            rebuffed|=n.equalsIgnoreCase("rebuffed.dll")||n.equalsIgnoreCase("rebuffed-ptr.dll");
            epoch|=n.equalsIgnoreCase("EpochConnection.dll");
        }
        if(coa)return "CoA / Descension";
        if(rebuffed)return "Wrath Rebuffed";
        if(epoch)return "Project Epoch Reborn";
        try {
            File exe = PublicClientValidator.executable(root);
            switch(PublicClientValidator.clientFamily(exe)) {
                case VANILLA:return vanillaLabel(WowClientVersion.read(exe));
                case TBC:return TBC;
                case WOTLK:return "WotLK 3.3.5a based";
                default:return "Unavailable";
            }
        } catch(java.io.IOException unreadable) {return "Unavailable";}
    }
    public static String safe(String value) {
        return value!=null && (value.equals("World of Warcraft - Forever")||value.equals("Unavailable")||value.equals("CoA / Descension")||
                value.equals("Wrath Rebuffed")||value.equals("Project Epoch Reborn")||value.equals("WotLK 3.3.5a based")||
                legacy(value))?value:"";
    }
}
