package com.winlator.core;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Build;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;

/** Supplies the GLIBC guest with the DNS servers of Android's current network. */
public final class RuntimeDns {
    private static final String TAG = "WrathRTRuntime";

    private RuntimeDns() {}

    /**
     * Refresh immediately before starting the guest. Only the active network is
     * considered, including a VPN when Android makes it the app's default.
     * A transient lack of network information leaves the last file intact.
     */
    public static boolean update(Context context, File rootDir) {
        try {
            ConnectivityManager manager =
                (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network network = manager == null ? null : manager.getActiveNetwork();
            LinkProperties properties = network == null ? null : manager.getLinkProperties(network);
            if (properties == null) {
                Log.w(TAG, "Guest DNS was not refreshed: no active Android network.");
                return false;
            }

            // Preserve Android's order and IPv6 scope identifiers. Loopback may
            // legitimately be a VPN's local DNS proxy, so do not filter it out.
            LinkedHashSet<String> servers = new LinkedHashSet<>();
            for (InetAddress address : properties.getDnsServers()) {
                if (!address.isAnyLocalAddress() && !address.isMulticastAddress()) {
                    String literal = address.getHostAddress();
                    if (literal != null && !literal.isEmpty()) servers.add(literal);
                }
            }
            if (servers.isEmpty()) {
                Log.w(TAG, "Guest DNS was not refreshed: active network has no DNS servers.");
                return false;
            }

            StringBuilder content = new StringBuilder("# Android active-network DNS\n");
            for (String server : servers) content.append("nameserver ").append(server).append('\n');
            writeAtomically(new File(rootDir, "etc/resolv.conf"), content.toString());

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && properties.isPrivateDnsActive()) {
                // resolv.conf configures direct DNS; it cannot reproduce Android's
                // Private DNS transport. Never substitute public DNS or bypass
                // the selected network to work around such a restriction.
                Log.w(TAG, "Android Private DNS is active; guest DNS uses the network servers directly.");
            }
            Log.i(TAG, "Guest DNS refreshed from Android (" + servers.size() + " servers).");
            return true;
        }
        catch (IOException | ErrnoException | SecurityException error) {
            Log.w(TAG, "Unable to refresh guest DNS; keeping the previous resolver file.", error);
            return false;
        }
    }

    private static void writeAtomically(File destination, String content)
            throws IOException, ErrnoException {
        File parent = destination.getParentFile();
        if (parent == null || !parent.isDirectory()) {
            throw new IOException("Guest resolver directory is missing");
        }
        File temporary = File.createTempFile(".wrathrt-resolv-", ".tmp", parent);
        try {
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                output.write(content.getBytes(StandardCharsets.US_ASCII));
                output.getFD().sync();
            }
            Os.chmod(temporary.getAbsolutePath(), 0644);
            Os.rename(temporary.getAbsolutePath(), destination.getAbsolutePath());
        }
        finally {
            temporary.delete();
        }
    }
}
