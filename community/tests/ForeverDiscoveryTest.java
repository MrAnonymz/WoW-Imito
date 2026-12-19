package com.winlator.wowmobile;

import com.winlator.wowmobile.official.ForeverExternalStorage;
import com.winlator.wowmobile.official.ForeverInstallation;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Actual temporary filesystem and metadata readers; never uses a player's files. */
public final class ForeverDiscoveryTest {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    private static File forever(Path root,String product,int architecture,boolean executable)throws Exception{
        Files.createDirectories(root.resolve("Data"));
        Path game=Files.createDirectories(root.resolve("_forever_"));
        String metadata="Branch!STRING:0|Active!DEC:1|Build Key!HEX:16|CDN Key!HEX:16|Version!STRING:0|Product!STRING:0\n"+
                "eu|1|5ada954223f7c409ea172361f5c9e565|55a5dda25b026279080cad451b6cbf73|1.60.1.70862|"+product+"\n";
        Files.write(root.resolve(".build.info"),metadata.getBytes(StandardCharsets.UTF_8));
        Path config=root.resolve("Data/config/5a/da/5ada954223f7c409ea172361f5c9e565");
        Files.createDirectories(config.getParent());Files.write(config,new byte[]{1});
        if(executable){
            ByteBuffer pe=ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN);
            pe.putShort(0,(short)0x5a4d);pe.putInt(60,128);pe.putInt(128,0x4550);
            pe.putShort(132,(short)architecture);pe.putShort(134,(short)1);
            pe.putShort(148,(short)240);pe.putShort(150,(short)2);pe.putShort(152,(short)0x20b);
            pe.putInt(408,512);pe.putInt(412,512);
            Files.write(game.resolve("Wow-arm64.exe"),pe.array());
        }
        Files.write(root.resolve("unchanged-player-file"),new byte[]{42});
        return root.toFile().getCanonicalFile();
    }
    private static File legacy(Path root)throws Exception{
        Files.createDirectories(root.resolve("Data"));Files.write(root.resolve("WoW.exe"),new byte[]{'M','Z'});
        return root.toFile().getCanonicalFile();
    }
    private static boolean legacyValid(File root){
        return new File(root,"WoW.exe").isFile()&&new File(root,"Data").isDirectory();
    }
    private static boolean modernValid(File root)throws IOException{
        ForeverInstallation.inspectExisting(root);return true;
    }
    private static ClientDiscovery.Result find(List<File> roots)throws Exception{
        return ClientDiscovery.refresh(roots,Collections.emptyList(),Collections.emptyList(),
                ForeverDiscoveryTest::legacyValid,ForeverDiscoveryTest::modernValid,()->false);
    }
    private static void erase(Path root)throws IOException{
        Files.walkFileTree(root,new SimpleFileVisitor<Path>(){
            @Override public FileVisitResult visitFile(Path path,BasicFileAttributes attrs)throws IOException{
                Files.delete(path);return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path path,IOException error)throws IOException{
                if(error!=null)throw error;Files.delete(path);return FileVisitResult.CONTINUE;
            }
        });
    }
    public static void main(String[] args)throws Exception{
        Path output=Paths.get(args[0]).toAbsolutePath().normalize();Files.createDirectories(output);
        Path temp=Files.createTempDirectory(output,"forever-discovery-");
        try{
            Path internal=Files.createDirectories(temp.resolve("internal")),sd=Files.createDirectories(temp.resolve("SD"));
            Path appFiles=Files.createDirectories(temp.resolve("app-private"));
            File arm=forever(sd.resolve("Games/Forever"),"wowf",0xaa64,true);
            File x64=forever(sd.resolve("Games/Repair-x64"),"wowf",0x8664,true);
            File partial=forever(internal.resolve("Games/Partial"),"wowf",0xaa64,false);
            File unrelated=forever(sd.resolve("Games/Other-product"),"wow",0xaa64,true);
            File wrath=legacy(internal.resolve("Games/Wrath"));
            File nested=legacy(arm.toPath().resolve("Data/do-not-scan"));
            byte[] original=Files.readAllBytes(arm.toPath().resolve(".build.info"));
            List<File> roots=Arrays.asList(internal.toFile(),sd.toFile(),sd.toFile());
            AtomicInteger legacyCalls=new AtomicInteger(),modernCalls=new AtomicInteger();
            ClientDiscovery.Result found=ClientDiscovery.refresh(roots,Collections.emptyList(),Collections.emptyList(),
                    root->{legacyCalls.incrementAndGet();return legacyValid(root);},
                    root->{modernCalls.incrementAndGet();return modernValid(root);},()->false);
            check(found.clients.equals(Collections.singletonList(wrath)),"Legacy client stays in its separate result list");
            check(found.foreverInstallations.size()==3&&found.foreverInstallations.containsAll(Arrays.asList(arm,x64,partial)),
                    "CASC installations discovered on internal storage and SD without a root WoW.exe");
            check(!found.foreverInstallations.contains(unrelated),"Other Blizzard product is not Forever");
            check(!found.clients.contains(nested)&&legacyCalls.get()==1,"CASC data tree is not traversed as legacy clients");
            check(modernCalls.get()==4,"Duplicate storage roots do not repeat metadata validation");
            check(ForeverInstallation.inspectExisting(arm).executable!=null,"Complete ARM64 metadata and PE recognized");
            check(ForeverInstallation.inspectExisting(x64).executable==null,"x64 import remains repairable, not ARM64 ready");
            check(ForeverInstallation.inspectExisting(partial).executable==null,"Missing executable remains detected, not ready");
            File absent=new File(arm,"Wow.exe");
            check(ForeverInstallation.manualFolder(arm,absent).equals(arm),"Manual Forever import bypasses classic executable requirement");
            check(ForeverInstallation.manualFolder(new File(arm,"Data"),absent).equals(arm),"Data resolves to complete parent");
            check(ForeverInstallation.manualFolder(new File(arm,"_forever_"),absent)!=null,"Flavor folder is accepted");
            check(ForeverInstallation.manualFolder(wrath,new File(wrath,"Wow.exe"))==null,"Classic client keeps its own validation");
            check(ForeverInstallation.manualFolder(partial,absent).equals(partial),"Allow repairable partial import");
            check(Arrays.equals(original,Files.readAllBytes(arm.toPath().resolve(".build.info"))),"Discovery never rewrites game metadata");
            check(!ForeverExternalStorage.configured(appFiles.toFile())&&!Files.exists(appFiles.resolve("forever")),
                    "Discovery never registers/mounts/creates private Forever setup");

            ClientDiscovery.Result oldApi=ClientDiscovery.refresh(roots,Collections.singletonList(wrath),
                    ForeverDiscoveryTest::legacyValid,()->false);
            check(oldApi.clients.contains(wrath)&&oldApi.foreverInstallations.isEmpty(),"Existing legacy-only API stays legacy-only");
            ClientDiscovery.Result cancelled=ClientDiscovery.refresh(roots,Collections.singletonList(wrath),Collections.singletonList(arm),
                    root->{throw new AssertionError("Cancelled legacy IO");},
                    root->{throw new AssertionError("Cancelled modern IO");},()->true);
            check(cancelled.visited==0&&cancelled.clients.isEmpty()&&cancelled.foreverInstallations.isEmpty(),"Cancel before any validation");

            List<File> savedLegacy=new ArrayList<>(Collections.singletonList(wrath));
            List<File> savedModern=new ArrayList<>(Arrays.asList(arm,arm,x64));
            ClientDiscovery.Result saved=ClientDiscovery.refresh(Collections.emptyList(),savedLegacy,savedModern,
                    ForeverDiscoveryTest::legacyValid,ForeverDiscoveryTest::modernValid,()->false);
            check(saved.foreverInstallations.size()==2&&saved.foreverInstallations.containsAll(Arrays.asList(arm,x64)),
                    "Known modern installs survive refresh with automatic discovery disabled");
            check(saved.clients.equals(Collections.singletonList(wrath))&&savedLegacy.size()==1&&savedModern.size()==3,
                    "Read-only refresh does not mix or mutate the caller's legacy/modern registries");
            modernCalls.set(0);
            ClientDiscovery.Result once=ClientDiscovery.refresh(roots,savedLegacy,Collections.singletonList(arm),
                    ForeverDiscoveryTest::legacyValid,root->{modernCalls.incrementAndGet();return modernValid(root);},()->false);
            check(once.foreverInstallations.size()==3&&modernCalls.get()==4,"Saved and discovered modern roots validate once");

            List<File> volumes=Collections.singletonList(sd.toFile());
            ForeverExternalStorage.select(appFiles.toFile(),arm,volumes,saved.clients);
            Path record=appFiles.resolve("forever/external-game.path");byte[] association=Files.readAllBytes(record);
            ForeverExternalStorage.select(appFiles.toFile(),new File(arm,"_forever_"),volumes,saved.clients);
            check(Arrays.equals(association,Files.readAllBytes(record)),"Modern selection and reselect do not reject their own root as legacy overlap");
            Path moved=arm.toPath().resolveSibling("Forever-card-unavailable");Files.move(arm.toPath(),moved);
            ClientDiscovery.Result missing=ClientDiscovery.refresh(Collections.emptyList(),savedLegacy,Collections.singletonList(arm),
                    ForeverDiscoveryTest::legacyValid,ForeverDiscoveryTest::modernValid,()->false);
            check(missing.foreverInstallations.isEmpty()&&missing.clients.contains(wrath),"Missing card is not offered as available and does not hide legacy clients");
            check(Arrays.equals(association,Files.readAllBytes(record)),"Missing-card revalidation does not delete the external association");
            Files.move(moved,arm.toPath());
            check(ClientDiscovery.refresh(Collections.emptyList(),savedLegacy,Collections.singletonList(arm),
                    ForeverDiscoveryTest::legacyValid,ForeverDiscoveryTest::modernValid,()->false).foreverInstallations.contains(arm),
                    "Known external install returns without a new scan after card reconnect");

            Path crowded=Files.createDirectories(temp.resolve("bounded"));
            for(int i=0;i<40;i++){
                Path path=crowded.resolve(String.format(Locale.ROOT,"game-%02d",i));
                if(i%2==0)legacy(path);else forever(path,"wowf",0xaa64,false);
            }
            ClientDiscovery.Result bounded=find(Collections.singletonList(crowded.toFile()));
            check(bounded.clients.size()+bounded.foreverInstallations.size()==32&&bounded.limited,
                    "Shared 32-client limit bounds mixed legacy and modern discovery");
            check(Files.readAllBytes(arm.toPath().resolve("unchanged-player-file"))[0]==42,
                    "All checks preserve external player content");
            System.out.println("PASS "+checks+" actual Forever discovery/storage checks");
        }finally{
            if(!temp.toAbsolutePath().normalize().startsWith(output))throw new IOException("Unsafe test cleanup");
            erase(temp);
        }
    }
}
