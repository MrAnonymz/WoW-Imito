package com.winlator.wowmobile;

import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Optional, pinned fallback. System drivers always have first choice. */
public final class WrathRTVulkanDriver {
    public static final String REVISION = "mesa-27-r1-interop-1";
    private static final String TURNIP_6XX7XX_REVISION = "turnip-6xx7xx-r1";
    private static final String TURNIP_6XX7XX_SHA256 = "65c95c05122a3c0528b8d5c9148633776a26eb9cde1c3440df1f9c66bcf6e6c8";
    private static final String PANVK_REVISION = "panvk-26.3.1-795ca7ff-dma-2";
    private static final String PANVK_SHA256 = "62c2b3f98ca987d5ab50b6f01e2d2c1c5b3ee995fe93666aa5da9415f65c3348";
    public final String id, file, sha256;
    WrathRTVulkanDriver(String id, String file, String sha256) {
        this.id=id; this.file=file; this.sha256=sha256;
    }
    public static WrathRTVulkanDriver eligible(String renderer, int api, long pageSize, String primaryAbi) {
        if (api<31 || !"arm64-v8a".equals(primaryAbi) || (pageSize!=4096 && pageSize!=16384)) return null;
        if (panvkCandidate(renderer))
            return new WrathRTVulkanDriver(PANVK_REVISION, "libimito_panvk.so", PANVK_SHA256);
        Matcher match=Pattern.compile("adreno\\s*(?:\\(tm\\))?\\s*([0-9]{3})(?:[^0-9]|$)")
                .matcher(renderer==null?"":renderer.toLowerCase(Locale.ROOT));
        if (!match.find()) return null;
        int model=Integer.parseInt(match.group(1));
        if (model==840 || model==830 || model==829 || model==825 || model==810)
            return new WrathRTVulkanDriver("turnip-gen8-v38", "libimito_turnip_gen8.so",
                    "7b0b16fb0c8fb7854868e77eb8b284a1e95789e32c1fd8b545ed91165bf78189");
        if (model>=600 && model<800)
            return new WrathRTVulkanDriver(TURNIP_6XX7XX_REVISION, "libimito_turnip_6xx7xx.so",
                    TURNIP_6XX7XX_SHA256);
        return null; // Future GPUs need an explicitly supported driver, never a guess.
    }
    /** Only schedules an isolated probe, never grants Vulkan eligibility.
     * This pinned PanVK implements kbase JM/CSF v6-v14. Midgard, future GPUs
     * and other vendors must not load it. The device/feature/readback/interop
     * checks remain mandatory, including on Android's 16-KiB page layout. */
    private static boolean panvkCandidate(String renderer) {
        String name = renderer == null ? "" : renderer.trim().toLowerCase(Locale.ROOT);
        return Pattern.compile("^(?:mali|immortalis)[- ]g(?:52|57|68|71|72|76|77|78|510|610|710|615|715|620|720|625|725|925)(?:[^0-9a-z].*|$)")
                .matcher(name).matches() || name.matches("^(?:mali|immortalis)[- ]g1[- ]ultra(?:[^0-9a-z].*|$)");
    }
    /** A newly bundled Mali driver gets one fresh attempt. Keep Adreno and
     * every unrelated GPU's established recovery history and shader identity. */
    public static String revision(String renderer) {
        return panvkCandidate(renderer) ? REVISION + "|" + PANVK_REVISION : REVISION;
    }
    public File verifiedFile(String nativeDir) {
        File candidate=new File(nativeDir,file);
        try (FileInputStream input=new FileInputStream(candidate)) {
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            byte[] bytes=new byte[65536]; int count;
            while((count=input.read(bytes))!=-1) hash.update(bytes,0,count);
            StringBuilder actual=new StringBuilder();
            for(byte b:hash.digest()) actual.append(String.format(Locale.ROOT,"%02x",b&255));
            return sha256.equals(actual.toString())?candidate:null;
        } catch(Exception error) {return null;}
    }
    public static boolean usable(int api, int flags) {
        return api>=((1<<22)|(1<<12)) && (flags&19)==19;
    }
    /** Native Wine/FEX/Forever still require the original AHB-import bit16.
     * A successful DMA import only establishes the Vortek-specific path; it
     * must never be promoted to bit16 or grant native-runtime eligibility.
     * These separate predicates prepare the measured fallback. The production
     * probe emits bit32 only after the independent DMA readback succeeds.
     */
    public static boolean usableVortek(int api, int flags) {
        return usable(api, flags) || testedLinearDma(api, flags);
    }
    public static boolean testedLinearDma(int api, int flags) {
        return api>=((1<<22)|(2<<12)) && (flags&35)==35;
    }
    public static boolean requiresLinearDma(int api, int flags) {
        return usableVortek(api, flags) && !usable(api, flags);
    }

    /** #440/#444 report visual corruption after a successful classic Vortek present. */
    public static boolean classicAdrenoSystemArtifacts(long vendor, long device, long driver, int api, int flags) {
        return vendor == 0x5143L && api == 0x00401080 && flags == 23 &&
                ((device == 0x07010000L && driver == 0x80267062L) ||
                 (device == 0x07030002L && driver == 0x80267000L));
    }

    public static boolean classicAdrenoTurnipReady(String id, String hash, int api, int flags) {
        return TURNIP_6XX7XX_REVISION.equals(id) && TURNIP_6XX7XX_SHA256.equals(hash) && usable(api, flags);
    }
    public static boolean classicDmaOutputFails(long device, String driver, int api, int flags) {
        return device == 0x74021000L && PANVK_REVISION.equals(driver) && requiresLinearDma(api, flags);
    }

    /** #378: verified BC2/BC3 sampling and presentation with bundled DXVK 1.10.3. */
    public static boolean classicLegacyDxvkOnA06(String model, int androidApi, long vendor, long device,
            int systemDriver, String id, String hash, int api, int flags) {
        return "SM-A065M".equals(model) && androidApi == 35 && vendor == 0x13b5L &&
                device == 0x74021000L && systemDriver == 0x0c401000 && PANVK_REVISION.equals(id) &&
                PANVK_SHA256.equals(hash) && api == 0x00403000 && flags == 31;
    }

    /** #378, explicit import only. The Redmi report has the same ICD as the
     * A06 texture test but advertises Vulkan 1.3.363. Automatic stays on GLES. */
    static boolean classicImportedPanvkLegacyDxvk(String model, int androidApi, long vendor, long device,
            int systemDriver, String hash, long driverVersion, int api, int flags) {
        return "2409BRN2CL".equals(model) && androidApi == 36 && vendor == 0x13b5L &&
                device == 0x74021000L && systemDriver == 0x0c401000 &&
                PANVK_SHA256.equals(hash) && driverVersion == 109060195L && api == 0x0040316b && flags == 31;
    }

    /** #446: this G77 and bundled DMA-only PanVK build repeatedly created
     * swapchains but the Wrath process exited before Vulkan presented a frame. */
    public static boolean classicPanvkStartupExitMatches(long device, int systemDriver,
            String hash, int api, int flags) {
        return device == 0x90800011L && systemDriver == 0x08001000 &&
                PANVK_SHA256.equals(hash) && api == 0x00403000 && flags == 47;
    }
    /** These driver combinations pass AHB readback but corrupt real game textures.
     * G925/G720 were reproduced locally; G52 native-AHB corruption is recorded
     * in #338/#355 (same pinned ICD, GPU revision and system driver). This is an
     * automatic-selection exclusion, not a claim that the ICD shader is fixed.
     * Explicit imports and other GPU/driver revisions keep their own selection. */
    public static boolean classicPanvkCorruptTiles(long device, int systemDriver,
            String driver, int api, int flags) {
        if (!PANVK_REVISION.equals(driver) || flags != 31) return false;
        // The same pinned ICD reports 1.3.0 on the A06 G52 r1/r49p1 and
        // 1.3.363 in #338. Keep this GPU/system-driver exclusion across those
        // API patch versions. A06 gameplay passed through the GLES fallback;
        // it does not establish the cause of the player's separate freeze.
        return (device == 0x74021000L && systemDriver == 0x0c401000 &&
                        (api == 0x0040316b || api == 0x00403000))
                || (device == 0xd8300010L && systemDriver == 0x0c401000 && api == 0x00404000)
                || (device == 0xc8700000L && systemDriver == 0x0b001000 &&
                        (api == 0x00403000 || api == 0x00404000));
    }
    /** Classic clients lost the device on the first RGBA present with these
     * GPU and system-driver revisions. Probe linear import before launching classic DXVK. */
    public static boolean probeClassicPanvkLinear(long device, int systemDriver) {
        return (device == 0xb8a31030L && systemDriver == 0x0b001000)
                || (device == 0xc8700010L && systemDriver == 0x0c401000)
                || (device == 0xe8800010L && systemDriver == 0x0d801000);
    }
    // Four low-memory BC decode failures on the G720 r1 in #286. The pinned
    // CSF driver defaults to lossy transcoding even when its first present succeeds.
    public static boolean classicPanvkExactTextures(long device, int systemDriver, String libraryHash, long driverVersion) {
        return PANVK_SHA256.equals(libraryHash) && driverVersion == 109060195 &&
                ((device == 0xc8700010L && systemDriver == 0x0c401000) ||
                 (device == 0xc8700000L && systemDriver == 0x0b001000));
    }

    public static boolean classicPanvkNativePresentLoss(long device, int systemDriver, String driver, int api) {
        if (!PANVK_REVISION.equals(driver) || !probeClassicPanvkLinear(device, systemDriver)) return false;
        // The G720 r1 can advertise Vulkan 1.3 or 1.4. Both builds expose the
        // same failing native presentation path. The caller checks DMA readback.
        return api == 0x00404000 || (api == 0x00403000 &&
                (device == 0xb8a31030L || device == 0xc8700010L));
    }
    public static boolean classicImportedPanvkLinear(long device, int systemDriver, String hash,
            long driverVersion, int api, int flags) {
        return PANVK_SHA256.equals(hash) && driverVersion == 109060195 && testedLinearDma(api, flags)
                && classicPanvkNativePresentLoss(device, systemDriver, PANVK_REVISION, api);
    }
    public static boolean usableModernVortek(int api, int flags) {
        return api>=((1<<22)|(3<<12)) && (flags&8)!=0 && usableVortek(api,flags);
    }
    /** Native modern DXVK needs its measured feature set and working presentation. */
    public static boolean usableModern(int api, int flags) {
        return api>=((1<<22)|(3<<12)) && (flags&27)==27;
    }
    public static boolean shouldProbeModernAlternative(String renderer, int androidApi, long pages,
            String abi, int systemApi, int systemFlags) {
        return eligible(renderer, androidApi, pages, abi)!=null && !usableModern(systemApi, systemFlags);
    }
    public static boolean shouldProbeAlternative(String renderer, int androidApi, long pages, String abi,
            int systemApi, int systemFlags, int fallback, boolean knownSystemIssue) {
        if (fallback >= 4 || eligible(renderer, androidApi, pages, abi) == null) return false;
        return fallback >= 2 || !usableVortek(systemApi, systemFlags) || knownSystemIssue;
    }
}
