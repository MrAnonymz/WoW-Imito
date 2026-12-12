package com.winlator.wowmobile.official;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Bounded readers for Blizzard metadata. These never modify a client or authenticate a player. */
public final class BlizzardPatchCatalog {
    public static final String FOREVER_PRODUCT = "wowf";
    public static final int MAX_METADATA_BYTES = 1024 * 1024;
    private static final List<String> REGIONS = Arrays.asList("us", "eu", "kr", "tw", "cn");

    private BlizzardPatchCatalog() {}

    public static final class Build {
        public final String region, version, buildKey, cdnKey, productKey;
        public final long buildId;

        private Build(String region, String version, String buildKey, String cdnKey,
                      String productKey, long buildId) throws IOException {
            this.region = checkedRegion(region);
            if (version == null || !version.matches("[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,10}"))
                throw invalid("Invalid game version");
            if (buildId < 1 || buildId > 0xffffffffL || versionBuild(version) != buildId)
                throw invalid("Inconsistent build identity");
            this.version = version;
            this.buildId = buildId;
            this.buildKey = checkedKey(buildKey);
            this.cdnKey = checkedKey(cdnKey);
            this.productKey = productKey == null || productKey.isEmpty() ? "" : checkedKey(productKey);
        }

        /** Content identity matters even if Blizzard retains a displayed version. */
        public boolean sameContent(Build other) {
            return other != null && region.equals(other.region) && version.equals(other.version)
                    && buildKey.equals(other.buildKey) && cdnKey.equals(other.cdnKey);
        }

        public boolean isOlderThan(Build installed) {
            return installed != null && buildId < installed.buildId;
        }
    }

    public static String versionsUrl(String region) throws IOException {
        checkedRegion(region);
        // The global version service carries every region. Mainland China needs
        // its separate official launcher; do not invent a CN service endpoint.
        return "https://" + ("eu".equals(region) ? "eu" : "us")
                + ".version.battle.net/" + FOREVER_PRODUCT + "/versions";
    }

    public static Build readVersions(byte[] bytes, String region) throws IOException {
        checkedRegion(region);
        Build found = null;
        for (Map<String, String> row : rows(bytes, "Region", "BuildConfig", "CDNConfig", "BuildId", "VersionsName")) {
            if (!region.equals(row.get("Region"))) continue;
            if (found != null) throw invalid("Multiple builds for the selected region");
            long id;
            try { id = Long.parseLong(row.get("BuildId")); }
            catch (NumberFormatException malformed) { throw invalid("Invalid build number"); }
            found = new Build(region, row.get("VersionsName"), row.get("BuildConfig"),
                    row.get("CDNConfig"), row.get("ProductConfig"), id);
        }
        if (found == null) throw invalid("The selected region is absent from the version service");
        return found;
    }

    /** Read only the active Forever row; other installed WoW products remain independent. */
    public static Build readInstalled(byte[] bytes, String region) throws IOException {
        checkedRegion(region);
        Build found = null;
        for (Map<String, String> row : rows(bytes, "Branch", "Active", "Build Key", "CDN Key", "Version", "Product")) {
            if (!FOREVER_PRODUCT.equals(row.get("Product")) || !region.equals(row.get("Branch"))
                    || !"1".equals(row.get("Active"))) continue;
            if (found != null) throw invalid("Multiple active Forever builds");
            String version = row.get("Version");
            found = new Build(region, version, row.get("Build Key"), row.get("CDN Key"), "", versionBuild(version));
        }
        if (found == null) throw invalid("No active Forever installation for the selected region");
        return found;
    }

    private static List<Map<String, String>> rows(byte[] bytes, String... required) throws IOException {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_METADATA_BYTES)
            throw invalid("Missing or oversized metadata");
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException malformed) { throw invalid("Invalid metadata encoding"); }
        if (text.startsWith("\ufeff")) text = text.substring(1);
        if (text.indexOf('\0') >= 0) throw invalid("Invalid metadata character");
        String[] columns = null;
        List<Map<String, String>> result = new ArrayList<>();
        for (String line : text.split("\\r?\\n", -1)) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.length() > 65536) throw invalid("Oversized metadata row");
            String[] values = line.split("\\|", -1);
            if (columns == null) {
                if (values.length > 64) throw invalid("Too many metadata columns");
                columns = new String[values.length];
                for (int i = 0; i < values.length; i++) {
                    int type = values[i].indexOf('!');
                    String name = type < 0 ? values[i] : values[i].substring(0, type);
                    if (name.isEmpty() || !name.equals(name.trim())) throw invalid("Invalid metadata header");
                    for (int j = 0; j < i; j++) if (name.equals(columns[j])) throw invalid("Duplicate metadata column");
                    columns[i] = name;
                }
                for (String name : required) if (!Arrays.asList(columns).contains(name))
                    throw invalid("Missing metadata column: " + name);
                continue;
            }
            if (values.length != columns.length) throw invalid("Truncated or malformed metadata row");
            if (result.size() >= 256) throw invalid("Too many metadata rows");
            Map<String, String> row = new LinkedHashMap<>();
            for (int i = 0; i < columns.length; i++) row.put(columns[i], values[i]);
            result.add(row);
        }
        if (columns == null || result.isEmpty()) throw invalid("Empty metadata table");
        return result;
    }

    private static String checkedRegion(String region) throws IOException {
        if (!REGIONS.contains(region)) throw invalid("Unsupported Battle.net region");
        return region;
    }

    private static String checkedKey(String key) throws IOException {
        if (key == null || !key.matches("[a-fA-F0-9]{32}")) throw invalid("Invalid content key");
        return key.toLowerCase(Locale.ROOT);
    }

    private static long versionBuild(String version) throws IOException {
        if (version == null) throw invalid("Missing game version");
        int dot = version.lastIndexOf('.');
        if (dot < 0) throw invalid("Invalid game version");
        try { return Long.parseLong(version.substring(dot + 1)); }
        catch (NumberFormatException malformed) { throw invalid("Invalid game build"); }
    }

    private static IOException invalid(String reason) { return new IOException(reason + "."); }
}
