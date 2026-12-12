package com.winlator.wowmobile.official;

import org.json.JSONException;
import org.json.JSONObject;

/** Edits launch preferences in place; never extracts or exposes account/token fields. */
public final class ForeverBattleNetSettings {
    private ForeverBattleNetSettings() { }

    public static String configure(String text) throws JSONException {
        return configure(text, false);
    }

    public static String configure(String text, boolean setup) throws JSONException {
        String bom = text.startsWith("\ufeff") ? "\ufeff" : "";
        JSONObject root = new JSONObject(text.substring(bom.length()));
        JSONObject games = root.optJSONObject("Games");
        if (games == null) {
            if (root.has("Games")) return text;
            games = new JSONObject(); root.put("Games", games);
        }
        boolean changed = false, matched = false, recognized = false;
        for (String key : new String[]{"wowf", "wow_forever"}) {
            if (!games.has(key)) continue;
            matched = true;
            JSONObject game = games.optJSONObject(key);
            if (game != null) { changed |= configureGame(game); recognized = true; }
        }
        if (!matched) {
            JSONObject game = new JSONObject(); games.put("wowf", game);
            changed = configureGame(game);
            recognized = true;
        }
        if (recognized) changed |= configureClient(root, setup);
        return changed ? bom + root.toString(4) + "\n" : text;
    }

    private static boolean configureClient(JSONObject root, boolean setup) throws JSONException {
        JSONObject client = root.optJSONObject("Client");
        if (client == null) {
            if (root.has("Client")) return false;
            client = new JSONObject(); root.put("Client", client);
        }
        // The launcher's ordinary "Exit Battle.net completely" preference.
        // Battle.net authenticates and starts the game before closing its UI;
        // its saved account and the next launch's update checks stay intact.
        // Setup may start a child that does not inherit --disable-gpu. Keep
        // an existing preference and seed older partially installed prefixes too.
        boolean seedGraphics = setup && !client.has("HardwareAcceleration");
        if (seedGraphics) client.put("HardwareAcceleration", "false");
        Object behavior = client.opt("GameLaunchWindowBehavior");
        if (behavior != null && !(behavior instanceof String)) return seedGraphics;
        if ("2".equals(behavior)) return seedGraphics;
        client.put("GameLaunchWindowBehavior", "2");
        return true;
    }

    private static boolean configureGame(JSONObject game) throws JSONException {
        Object original = game.opt("AdditionalLaunchArguments");
        if (original != null && !(original instanceof String)) return false;
        String old = original == null ? "" : (String) original;
        String next = directX11Arguments(old);
        if (old.equals(next)) return false;
        game.put("AdditionalLaunchArguments", next);
        return true;
    }

    public static String directX11Arguments(String arguments) {
        // Match complete argument tokens, preserving quoted values and all unrelated options.
        java.util.regex.Matcher tokens = java.util.regex.Pattern.compile("\"[^\"]*\"|[^\\s\"]+").matcher(arguments);
        StringBuilder result = new StringBuilder();
        while (tokens.find()) {
            String token = tokens.group();
            String option = token.startsWith("\"") && token.endsWith("\"")
                    ? token.substring(1, token.length() - 1) : token;
            if (option.matches("(?i)-d3d(?:11(?:legacy)?|12)")) continue;
            if (result.length() != 0) result.append(' ');
            result.append(token);
        }
        if (result.length() != 0) result.append(' ');
        return result.append("-d3d11").toString();
    }
}
