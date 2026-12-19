package com.winlator.wowmobile;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
public final class ClientDiscoveryTest {
    static int checks;
    static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    static File client(Path parent,String name)throws Exception {
        Path dir=Files.createDirectories(parent.resolve(name));Files.createDirectories(dir.resolve("Data/enUS"));
        Files.write(dir.resolve("WoW.EXE"),new byte[]{'M','Z'});return dir.toFile().getCanonicalFile();
    }
    public static void main(String[] args)throws Exception {
        Path temp=Files.createTempDirectory(Paths.get(args[0]),"discovery-");
        try {
            Path internal=Files.createDirectories(temp.resolve("internal")),sd=Files.createDirectories(temp.resolve("SD"));
            File a=client(internal,"Games/First"),b=client(sd,"Games/Second"),hidden=client(internal,"Android/data/private"),nested=client(a.toPath(),"Interface/AddOns/Fake");
            AtomicInteger validations=new AtomicInteger();
            ClientDiscovery.Result found=ClientDiscovery.scan(Arrays.asList(internal.toFile(),sd.toFile(),internal.toFile()),f->{validations.incrementAndGet();return true;},()->false);
            check(found.clients.size()==2 && found.clients.contains(a)&&found.clients.contains(b),"internal+SD, mixed case and duplicate-root discovery");
            check(!found.clients.contains(hidden)&&!found.clients.contains(nested)&&validations.get()==2,"skip Android private storage and stop at game root");
            check(ClientDiscovery.scan(Arrays.asList(internal.toFile()),f->true,()->true).visited==0,"cancel before IO");
            check(ClientDiscovery.scan(Arrays.asList(internal.toFile()),f->true,()->false,1,10,6000).limited,"node limit");
            check(ClientDiscovery.scan(Arrays.asList(internal.toFile()),f->true,()->false,12000,0,6000).limited,"depth limit");
            check(ClientDiscovery.scan(Arrays.asList(internal.toFile()),f->true,()->false,12000,10,0).limited,"time limit");
            check(ClientDiscovery.scan(Arrays.asList(internal.toFile(),sd.toFile()),f->{if(f.equals(a))throw new IOException("incomplete");return true;},()->false).clients.equals(Arrays.asList(b)),"invalid first client does not stop next volume");
            Path unusual=Files.createDirectories(temp.resolve("removable"));
            File deep=client(unusual,".games/01/02/03/04/05/06/07/08/09/10/11/Wrath");
            File media=client(unusual,"Android/media/library/Vanilla");
            File namedAndroid=client(unusual,"My games/Android/data/TBC");
            File incomplete=client(unusual,"Incomplete");
            File inside=client(incomplete.toPath(),"other/WoW");
            List<File> exhaustive=ClientDiscovery.refresh(Arrays.asList(unusual.toFile()),Collections.emptyList(),
                    root->!root.equals(incomplete),()->false).clients;
            check(exhaustive.size()==4 && exhaustive.containsAll(Arrays.asList(deep,media,namedAndroid,inside)),
                    "deep or hidden installs, public Android/media and valid install under incomplete root");
            ClientDiscovery.Result quick=ClientDiscovery.refresh(Arrays.asList(unusual.toFile()),Collections.emptyList(),
                    Collections.emptyList(),root->!root.equals(incomplete),null,()->false,true);
            check(quick.limited && !quick.clients.contains(deep) && quick.clients.contains(media),"quick lookup is bounded");
            check(ClientDiscovery.refresh(Arrays.asList(unusual.toFile()),Arrays.asList(deep),Collections.emptyList(),
                    root->true,null,()->false,true).clients.contains(deep),"saved hidden client retained during quick lookup");
            // Same running app, same storage roots: a later copy must become
            // discoverable without deleting or re-adding the first client.
            Path growing=Files.createDirectories(temp.resolve("growing"));
            List<File> roots=Arrays.asList(growing.toFile());
            File first=client(growing,"WoW/First");
            check(ClientDiscovery.scan(roots,f->true,()->false).clients.equals(Arrays.asList(first)),"initial library has one client");
            File second=client(growing,"WoW/Second");
            ClientDiscovery.Result two=ClientDiscovery.scan(roots,f->true,()->false);
            check(two.clients.size()==2&&two.clients.contains(first)&&two.clients.contains(second),"later copy adds second client and retains first");
            Path copying=Files.createDirectories(growing.resolve("WoW/Third/Data"));
            check(ClientDiscovery.scan(roots,f->true,()->false).clients.size()==2,"incomplete copy is not offered");
            Files.write(copying.getParent().resolve("Wow.exe"),new byte[]{'M','Z'});
            ClientDiscovery.Result three=ClientDiscovery.scan(roots,f->true,()->false);
            check(three.clients.size()==3&&three.clients.contains(first)&&three.clients.contains(second),"completed later copy appears on refresh");
            // A formerly valid cached entry must not survive an incomplete copy,
            // but a remembered private/deep install outside discovery must survive.
            File removed=client(growing,"OldClient");
            List<File> saved=Arrays.asList(removed,hidden,first);
            ClientDiscovery.Validator complete=f->new File(f,"Data").isDirectory();
            Files.delete(removed.toPath().resolve("Data/enUS"));Files.delete(removed.toPath().resolve("Data"));
            ClientDiscovery.Result refreshed=ClientDiscovery.refresh(roots,saved,complete,()->false);
            check(!refreshed.clients.contains(removed),"incomplete saved client is evicted from availability");
            check(refreshed.clients.contains(hidden)&&refreshed.clients.contains(first)&&refreshed.clients.contains(second),"saved private install and valid discovered clients survive refresh");
            check(new File(removed,"WoW.EXE").isFile(),"refresh never deletes incomplete game files");
            Files.createDirectories(removed.toPath().resolve("Data"));
            check(ClientDiscovery.refresh(Collections.emptyList(),saved,complete,()->false).clients.contains(removed),"remembered install returns after data/storage is restored, even with discovery off");
            AtomicInteger refreshCalls=new AtomicInteger();
            ClientDiscovery.Result once=ClientDiscovery.refresh(roots,Arrays.asList(first,first),f->{refreshCalls.incrementAndGet();return complete.accept(f);},()->false);
            check(once.clients.size()==4&&refreshCalls.get()==4,"saved and discovered copies validate once and deduplicate");
            check(ClientDiscovery.refresh(roots,saved,f->{throw new AssertionError("cancel must prevent IO");},()->true).clients.isEmpty(),"cancel refresh before validation");
            check(ClientDiscovery.refresh(Collections.emptyList(),Arrays.asList(hidden,first),f->{if(f.equals(hidden))throw new SecurityException("card unavailable");return true;},()->false).clients.equals(Arrays.asList(first)),"unavailable saved storage does not hide other clients");
            check(GameClientIdentity.detect(a).equals("Unavailable"),"stub executable is not mislabeled as a supported client");
            Files.write(a.toPath().resolve("EpochConnection.DLL"),new byte[0]);
            check(GameClientIdentity.detect(a).equals("Project Epoch Reborn"),"case insensitive Epoch classification");
            Files.write(b.toPath().resolve("rebuffed.dll"),new byte[0]);
            check(GameClientIdentity.detect(b).equals("Wrath Rebuffed"),"Rebuffed classification");
            Files.write(b.toPath().resolve("Ascension.exe"),new byte[0]);
            check(GameClientIdentity.detect(b).equals("CoA / Descension"),"modified entry point wins");
            check(GameClientIdentity.safe("user@private.example").isEmpty(),"identity privacy allowlist");
            System.out.println("PASS: "+checks+" discovery/identity checks");
        }finally{try(java.util.stream.Stream<Path> paths=Files.walk(temp)){for(Path p:paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.delete(p);}}
    }
}
