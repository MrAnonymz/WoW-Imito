package com.winlator.wowmobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.Locale;

/** Keep a known desktop DXVK from overriding the device-selected mobile renderer. */
public final class PublicClientGraphics {
    private PublicClientGraphics() {}
    // Exact official desktop wrappers, not arbitrary server hooks. Native DLL
    // load order would otherwise bypass the selected Vulkan/OpenGL renderer.
    private static final String COA_D3D9 = "3d6b529dc4f7f55639aad580e81b2939ab1489cdbb9f1550dce74e41656bbf5b";
    // OctoLauncher HTTPS webseed, DXVK v2.7.1-1-gplasync. Same file in issue #33.
    private static final String OCTO_D3D9 = "a2cd6841e102f37189527c118ec416fa5071ac4d3120762973d9a0c6c5fd067e";
    // Official desktop DXVK 3.1.1 x32; exact SHA reported by OnePlus in #32.
    private static final String DESKTOP_311_D3D9 = "265888c31ca78dffa290c39cb7e50bfb02762590e41927906e46fb32f01497fa";
    // Official DXVK 2.4.1 x32. Reports #46/#47: this client-local DLL takes
    // precedence over our 1.10.3 on a Vulkan 1.1 device. Never infer a wrapper
    // from its filename: retain unknown server hooks and preserve the original.
    private static final String DESKTOP_241_D3D9 = "cc556331fc3388989749620bceead4c2da95c3932ed38cf5cc24f3f0a878866e";

    public static void prepare(File root) throws IOException {
        File dll=PublicClientValidator.child(root,"d3d9.dll");
        if (!dll.exists()) return;
        boolean ascension=PublicClientValidator.isAscension(root);
        String checksum=(!Files.isSymbolicLink(dll.toPath()) && dll.isFile() && dll.length()<=64L*1024*1024)?hash(dll):"";
        if (!COA_D3D9.equals(checksum) && !OCTO_D3D9.equals(checksum) &&
                !DESKTOP_311_D3D9.equals(checksum) && !DESKTOP_241_D3D9.equals(checksum)) {
            if (!ascension) return; // Unknown client hooks retain their old behaviour.
            throw new IOException("This modified client has an unrecognised desktop d3d9.dll. " +
                    "It has been left unchanged. Use a separate client copy without that graphics wrapper.");
        }
        File directory=new File(root,".wow-imito/desktop-graphics");
        Path base=root.getCanonicalFile().toPath();
        for(File part:new File[]{directory.getParentFile(),directory}) {
            if (Files.isSymbolicLink(part.toPath()) || !part.getCanonicalFile().toPath().startsWith(base))
                throw new IOException("Unsafe graphics backup folder.");
            if (!part.isDirectory() && !part.mkdir()) throw new IOException("Cannot create graphics backup.");
        }
        File backup=new File(directory,"d3d9-"+checksum+".dll");
        if (backup.exists()) {
            if (Files.isSymbolicLink(backup.toPath()) || !backup.isFile() || !checksum.equals(hash(backup)))
                throw new IOException("The desktop graphics backup has changed. No client files were replaced.");
            Files.delete(dll.toPath());
        } else {
            // Same filesystem rename: interruption cannot leave a partial DLL.
            Files.move(dll.toPath(),backup.toPath(),StandardCopyOption.ATOMIC_MOVE);
        }
        File note=new File(directory,"RESTORE.txt");
        if (!note.exists()) Files.write(note.toPath(),(
                "WoW Imito uses the mobile renderer selected for your device.\r\n"+
                "The original desktop d3d9.dll is preserved here unchanged.\r\n"+
                "To restore it for PC use, close the game and copy the original d3d9-<sha256>.dll\r\n"+
                "into the client folder as d3d9.dll.\r\n").getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);
    }
    private static String hash(File file) throws IOException {
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            try(InputStream input=new FileInputStream(file)) {
                byte[] buffer=new byte[65536];int n;
                while((n=input.read(buffer))!=-1) digest.update(buffer,0,n);
            }
            StringBuilder text=new StringBuilder();
            for(byte b:digest.digest()) text.append(String.format(Locale.ROOT,"%02x",b&255));
            return text.toString();
        } catch(NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
