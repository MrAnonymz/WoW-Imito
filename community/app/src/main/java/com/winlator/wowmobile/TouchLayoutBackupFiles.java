package com.winlator.wowmobile;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Local SavedVariables inventory. Backup labels are matched only against paths found on disk. */
final class TouchLayoutBackupFiles {
    private static final int JOURNAL_MAGIC_V1 = 0x494D4C31;
    private static final int JOURNAL_MAGIC_V2 = 0x494D4C32;
    private static final int JOURNAL_MAGIC = 0x494D4C33;
    private static final int HASH_BYTES = 32;
    private static final int MAX_CHANGES = TouchLayoutBackupData.MAX_CHARACTERS + 1;
    // The originals and all length-prefixed UTF fields fit below this limit.
    private static final long MAX_JOURNAL_BYTES = 64L * 1024 * 1024;

    private TouchLayoutBackupFiles() {}

    static List<Account> accounts(Path root, TouchLayoutBackupData.Client client) throws IOException {
        List<Account> found = new ArrayList<>();
        Path install = root.toRealPath();
        Path accountRoot = child(child(install,"WTF"),"Account");
        for (Path account : directories(accountRoot)) {
            if (named(account,"SavedVariables")) continue;
            Map<TouchLayoutBackupData.CharacterKey,Path> characters = new LinkedHashMap<>();
            for (Path realm : directories(account)) {
                if (named(realm,"SavedVariables")) continue;
                for (Path character : directories(realm)) {
                    if (named(character,"SavedVariables")) continue;
                    if (characters.size() >= TouchLayoutBackupData.MAX_CHARACTERS) throw new IOException("Too many local character folders");
                    TouchLayoutBackupData.CharacterKey key = new TouchLayoutBackupData.CharacterKey(
                            realm.getFileName().toString(),character.getFileName().toString());
                    characters.put(key,settings(character,client));
                }
            }
            if (!characters.isEmpty()) found.add(new Account(install, account, client, settings(account,client), characters));
        }
        return found;
    }

    private static Path settings(Path directory, TouchLayoutBackupData.Client client) throws IOException {
        return child(child(directory,"SavedVariables"),client.savedVariablesName());
    }

    private static boolean named(Path path,String label) {
        return path.getFileName().toString().equalsIgnoreCase(label);
    }

    private static Path child(Path parent,String label) throws IOException {
        Path match = null;
        if (Files.isDirectory(parent,LinkOption.NOFOLLOW_LINKS)) {
            try (DirectoryStream<Path> entries=Files.newDirectoryStream(parent)) {
                for (Path entry : entries) {
                    if (!named(entry,label)) continue;
                    if (match!=null || Files.isSymbolicLink(entry)) throw new IOException("Ambiguous local SavedVariables location");
                    match=entry;
                }
            }
        }
        return match==null?parent.resolve(label):match;
    }

    private static List<Path> directories(Path parent) throws IOException {
        List<Path> result=new ArrayList<>();
        if (Files.isDirectory(parent,LinkOption.NOFOLLOW_LINKS)) {
            try (DirectoryStream<Path> entries=Files.newDirectoryStream(parent)) {
                for (Path entry : entries) if (Files.isDirectory(entry,LinkOption.NOFOLLOW_LINKS))result.add(entry);
            }
        }
        result.sort((first,second)->first.getFileName().toString().compareToIgnoreCase(second.getFileName().toString()));
        return result;
    }

    static String read(InputStream input,int limit) throws IOException {
        return decodeText(readBytes(input, limit));
    }

    private static byte[] readBytes(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream contents=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192];
        int size;
        while((size=input.read(buffer))!=-1) {
            if (size>limit-contents.size())throw new IOException("Touch UI layout file is too large");
            contents.write(buffer,0,size);
        }
        return contents.toByteArray();
    }

    private static String decodeText(byte[] contents) throws IOException {
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(contents)).toString();
    }

    private static byte[] readSettings(Path path) throws IOException {
        try {
            if (!Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile())
                throw new IOException("Invalid local SavedVariables file");
        } catch (NoSuchFileException absent) {
            return null;
        }
        try (InputStream input=Files.newInputStream(path, StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS)) {
            return readBytes(input,TouchLayoutBackupData.MAX_SAVED_VARIABLES_BYTES);
        }
    }

    static final class Account {
        final Path install;
        final Path folder;
        final TouchLayoutBackupData.Client client;
        final Map<TouchLayoutBackupData.CharacterKey,Path> characters;
        private final Path settings;

        Account(Path install,Path folder,TouchLayoutBackupData.Client client,Path settings,
                Map<TouchLayoutBackupData.CharacterKey,Path> characters) {
            this.install=install;
            this.folder=folder;
            this.client=client;
            this.settings=settings;
            this.characters=characters;
        }

        TouchLayoutBackupData export() throws IOException {
            Map<TouchLayoutBackupData.CharacterKey,String> contents=new LinkedHashMap<>();
            for (Map.Entry<TouchLayoutBackupData.CharacterKey,Path> entry : characters.entrySet())
                contents.put(entry.getKey(),readLocal(entry.getValue()));
            return TouchLayoutBackupData.create(client,readLocal(settings),contents);
        }

        String readLocal(Path target) throws IOException {
            if (!target.normalize().startsWith(folder) || !target.toFile().getCanonicalFile().toPath().equals(target))
                throw new IOException("Local SavedVariables path changed");
            byte[] contents = readSettings(target);
            return contents == null ? null : decodeText(contents);
        }

        ImportPlan preview(TouchLayoutBackupData backup) throws IOException {
            if (backup.client()!=client)throw new IOException("Layout backup is for another client family");
            List<Change> changes = new ArrayList<>();
            int matches = 0;
            for (TouchLayoutBackupData.CharacterKey key : backup.characters()) {
                Path target=characters.get(key);
                if (target==null) continue;
                matches++;
                String before=readLocal(target);
                Change.add(changes,key,target,before,backup.mergeCharacter(key,before));
            }
            String accountBefore=readLocal(settings);
            Change.add(changes,null,settings,accountBefore,backup.mergeAccount(accountBefore));
            return new ImportPlan(this,matches,backup.characters().size()-matches,changes);
        }
    }

    static final class ImportPlan {
        final Account account;
        final int matches, skipped;
        private final List<Change> changes;
        ImportPlan(Account account,int matches,int skipped,List<Change> changes) {
            this.account=account;
            this.matches=matches;
            this.skipped=skipped;
            this.changes=changes;
        }
        boolean hasChanges() { return !changes.isEmpty(); }

        /** Call with the game closed and the same client lease held again. */
        void apply(Path filesDir) throws IOException {
            apply(filesDir, null);
        }

        void apply(Path filesDir, String owner) throws IOException {
            if (!hasChanges()) return;
            PreparedImport prepared = prepare(filesDir, owner);
            try {
                prepared.publishMarker();
                for (Change change : changes) {
                    Path target = unchangedTarget(change);
                    writeSettings(target, change.after.getBytes(StandardCharsets.UTF_8), change.original());
                }
                if (prepared.marker == null) Files.delete(prepared.journal);
            } catch (IOException failure) {
                try { recover(filesDir, account.install, account.client, owner); }
                catch (IOException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
            // Removing the shared marker is the commit, even if private cleanup is interrupted.
            if (prepared.marker != null) {
                prepared.marker.remove(account.install);
                Files.delete(prepared.journal);
            }
            forceDirectory(prepared.journal.getParent());
        }

        Path prepare(Path filesDir) throws IOException { return prepare(filesDir, null).journal; }

        PreparedImport prepare(Path filesDir, String owner) throws IOException {
            if (!hasChanges()) throw new IOException("Layout import has no changes");
            UUID transaction = UUID.randomUUID();
            Marker marker = null;
            if (owner != null) {
                requireOwner(owner);
                if (account.client == TouchLayoutBackupData.Client.FOREVER)
                    throw new IOException("Unexpected shared layout import owner");
                Marker pending = Marker.read(account.install);
                if (pending != null) {
                    if (!owner.equals(pending.owner) || account.client != pending.client || Files.notExists(journalPath(filesDir,
                            installId(account.install, pending.client)), LinkOption.NOFOLLOW_LINKS))
                        throw new PeerConflict(pending.token(account.install, owner));
                    throw new IOException("Layout import recovery is pending");
                }
                marker = new Marker(owner, account.client, transaction);
            }
            byte[] installId = installId(account.install, account.client);
            Path journal = journalPath(filesDir, installId);
            if (!Files.notExists(journal, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Layout import recovery is pending");
            for (Change change : changes) {
                unchangedTarget(change);
            }
            Path staging = journalStaging(journal);
            Files.deleteIfExists(staging);
            try {
                try (FileChannel channel = FileChannel.open(staging, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                     DataOutputStream output = new DataOutputStream(new BufferedOutputStream(Channels.newOutputStream(channel)))) {
                    output.writeInt(marker == null ? JOURNAL_MAGIC_V2 : JOURNAL_MAGIC);
                    output.write(installId);
                    output.writeLong(transaction.getMostSignificantBits());
                    output.writeLong(transaction.getLeastSignificantBits());
                    if (marker != null) output.writeUTF(owner);
                    output.writeUTF(account.folder.getFileName().toString());
                    output.writeInt(changes.size());
                    for (Change change : changes) {
                        output.writeBoolean(change.character != null);
                        if (change.character != null) {
                            output.writeUTF(change.character.realm());
                            output.writeUTF(change.character.name());
                        }
                        output.writeUTF(account.install.relativize(change.target).toString());
                        byte[] before = change.original();
                        output.writeInt(before == null ? -1 : before.length);
                        if (before != null) output.write(before);
                        output.write(sha256(change.after.getBytes(StandardCharsets.UTF_8)));
                    }
                    output.flush();
                    channel.force(true);
                }
                Files.move(staging, journal, StandardCopyOption.ATOMIC_MOVE);
                forceDirectory(journal.getParent());
                return new PreparedImport(journal, account.install, marker);
            } finally {
                Files.deleteIfExists(staging);
            }
        }

        private Path unchangedTarget(Change change) throws IOException {
            Path target = findTarget(account.install, account.client, account.folder.getFileName().toString(),
                    change.character, account.install.relativize(change.target).toString());
            if (!Arrays.equals(change.original(), readSettings(target)))
                throw new IOException("Local layouts changed after preview");
            return target;
        }
    }

    static final class PreparedImport {
        final Path journal;
        private final Path install;
        private final Marker marker;

        private PreparedImport(Path journal, Path install, Marker marker) {
            this.journal = journal;
            this.install = install;
            this.marker = marker;
        }

        void publishMarker() throws IOException {
            if (marker != null) marker.publish(install);
        }
    }

    private static final class Change {
        final TouchLayoutBackupData.CharacterKey character;
        final Path target;
        final String before, after;
        Change(TouchLayoutBackupData.CharacterKey character, Path target, String before, String after) {
            this.character = character;
            this.target = target;
            this.before = before;
            this.after = after;
        }
        static void add(List<Change> list, TouchLayoutBackupData.CharacterKey character, Path target, String before, String after) {
            if(before==null && after.isEmpty())return;
            if(!Objects.equals(before,after))list.add(new Change(character,target,before,after));
        }
        byte[] original() { return before == null ? null : before.getBytes(StandardCharsets.UTF_8); }
    }

    /** Recover one installation while holding its game lease. */
    static void recover(Path filesDir, Path root, TouchLayoutBackupData.Client client) throws IOException {
        recover(filesDir, root, client, null);
    }

    static void recover(Path filesDir, Path root, TouchLayoutBackupData.Client client, String owner) throws IOException {
        recoverInternal(filesDir, root, client, owner, null);
    }

    static final class Conflict extends IOException {
        private final String token;

        private Conflict(String token) {
            super("Local SavedVariables changed after layout import started");
            this.token = token;
        }

        String token() { return token; }
    }

    static final class PeerConflict extends IOException {
        private final String token;

        private PeerConflict(String token) {
            super("An installation-wide layout import is pending");
            this.token = token;
        }

        String token() { return token; }
    }

    /** Forget the selected peer marker under the same installation lease. */
    static void clearPeerMarker(Path root, String owner, String token) throws IOException {
        requireOwner(owner);
        Path install = root.toRealPath();
        Marker marker = Marker.read(install);
        if (marker == null || !marker.token(install, owner).equals(token))
            throw new IOException("Layout conflict confirmation changed");
        marker.remove(install);
    }

    private static void requireOwner(String owner) throws IOException {
        if (!"private-edition".equals(owner) && !"public-edition".equals(owner))
            throw new IOException("Unknown layout import owner");
    }

    private static final class Marker {
        private static final int MAGIC = 0x494D5031;
        private static final String NAME = "touch-layout.pending";
        private static final int MAX_BYTES = 128;

        final String owner;
        final TouchLayoutBackupData.Client client;
        final UUID transaction;

        Marker(String owner, TouchLayoutBackupData.Client client, UUID transaction) {
            this.owner = owner;
            this.client = client;
            this.transaction = transaction;
        }

        private static Path at(Path install) throws IOException {
            requireRealDirectory(install);
            Path directory = child(install, ".imito-update");
            if (!Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) requireRealDirectory(directory);
            return child(directory, NAME);
        }

        static Marker read(Path install) throws IOException { return readAt(at(install)); }

        private static Marker readAt(Path target) throws IOException {
            if (Files.notExists(target, LinkOption.NOFOLLOW_LINKS)) return null;
            if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Invalid shared layout import marker");
            try (InputStream source = Files.newInputStream(target, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                byte[] bytes = readBytes(source, MAX_BYTES);
                try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes))) {
                    if (input.readInt() != MAGIC) throw new IOException("Invalid shared layout import marker version");
                    String owner = input.readUTF();
                    requireOwner(owner);
                    TouchLayoutBackupData.Client client = TouchLayoutBackupData.Client.valueOf(input.readUTF());
                    UUID transaction = new UUID(input.readLong(), input.readLong());
                    if (client == TouchLayoutBackupData.Client.FOREVER || transaction.version() != 4
                            || transaction.variant() != 2 || input.read() != -1)
                        throw new IOException("Invalid shared layout import marker");
                    return new Marker(owner, client, transaction);
                }
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Invalid shared layout import marker", invalid);
            }
        }

        String token(Path install, String reader) {
            String identification = owner + '\0' + transaction + '\0' + reader + '\0' + hex(installId(install, client));
            return hex(sha256(identification.getBytes(StandardCharsets.UTF_8)));
        }

        boolean matches(Journal journal) {
            return owner.equals(journal.owner) && transaction.equals(journal.transaction);
        }

        void publish(Path install) throws IOException {
            Path target = at(install);
            if (!Files.notExists(target, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Shared layout import recovery is pending");
            Path directory = target.getParent();
            if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(directory);
            requireRealDirectory(directory);
            Path staging = Files.createTempFile(directory, ".touch-layout-", ".tmp");
            try {
                try (FileChannel channel = FileChannel.open(staging, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                     DataOutputStream output = new DataOutputStream(Channels.newOutputStream(channel))) {
                    output.writeInt(MAGIC);
                    output.writeUTF(owner);
                    output.writeUTF(client.name());
                    output.writeLong(transaction.getMostSignificantBits());
                    output.writeLong(transaction.getLeastSignificantBits());
                    output.flush();
                    channel.force(true);
                }
                Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE);
                forceDirectory(directory);
                // The lease may just have created .imito-update.
                forceDirectory(install);
            } finally {
                Files.deleteIfExists(staging);
            }
        }

        void remove(Path install) throws IOException {
            Path target = at(install);
            Marker current = readAt(target);
            if (current == null || !owner.equals(current.owner) || client != current.client
                    || !transaction.equals(current.transaction))
                throw new IOException("Shared layout import marker changed");
            Files.delete(target);
            forceDirectory(target.getParent());
        }

        static void ensureAbsent(Path install) throws IOException {
            Path target = at(install);
            if (!Files.notExists(target, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Shared layout import marker changed");
            Path directory = target.getParent();
            forceDirectory(Files.notExists(directory, LinkOption.NOFOLLOW_LINKS) ? install : directory);
        }
    }

    /** Recheck a confirmed content conflict while holding the same installation lease. */
    static void keepCurrent(Path filesDir, Path root, TouchLayoutBackupData.Client client, String token) throws IOException {
        keepCurrent(filesDir, root, client, null, token);
    }

    static void keepCurrent(Path filesDir, Path root, TouchLayoutBackupData.Client client, String owner, String token) throws IOException {
        if (token == null) throw new IOException("Layout conflict confirmation changed");
        recoverInternal(filesDir, root, client, owner, token);
    }

    private static void recoverInternal(Path filesDir, Path root, TouchLayoutBackupData.Client client, String owner,
                                        String token) throws IOException {
        Path install = root.toRealPath();
        Marker marker = null;
        if (owner != null) {
            requireOwner(owner);
            marker = Marker.read(install);
            if (marker != null && (!owner.equals(marker.owner) || client != marker.client))
                throw new PeerConflict(marker.token(install, owner));
        }
        TouchLayoutBackupData.Client journalClient = marker == null ? client : marker.client;
        if (journalClient == null) {
            if (token != null) throw new IOException("Layout conflict confirmation changed");
            if (owner != null) recoverWithoutFamily(filesDir, install, owner);
            return;
        }
        byte[] installId = installId(install, journalClient);
        Path journal = journalPath(filesDir, installId);
        if (marker != null && Files.notExists(journal, LinkOption.NOFOLLOW_LINKS))
            throw new PeerConflict(marker.token(install, owner));
        if (token == null) {
            Files.deleteIfExists(journalStaging(journal));
            if (marker == null && Files.notExists(journal, LinkOption.NOFOLLOW_LINKS)) return;
        }
        Journal pending = readJournal(journal, installId);
        if (token != null && !pending.token.equals(token)) throw new IOException("Layout conflict confirmation changed");
        if (marker != null) {
            if (!marker.matches(pending)) throw new IOException("Shared layout import marker does not match the journal");
        } else if (pending.owner != null) {
            if (token != null) throw new IOException("Layout conflict confirmation changed");
            discardMarkerlessJournal(install, journal, pending, owner);
            return;
        }

        boolean contentConflict = false;
        IOException incomplete = null;
        for (int i = pending.entries.size() - 1; i >= 0; i--) {
            JournalEntry entry = pending.entries.get(i);
            try {
                Path target = findTarget(install, client, pending.accountName, entry.character, entry.relative);
                if (!entry.undo(target)) contentConflict = true;
            } catch (IOException failure) {
                if (incomplete == null) incomplete = new IOException("Layout import recovery is incomplete");
                incomplete.addSuppressed(failure);
            }
        }
        if (incomplete != null) throw incomplete;
        if (token == null && contentConflict) throw new Conflict(pending.token);
        if (token != null && !token.equals(journalToken(journal))) throw new IOException("Layout conflict confirmation changed");
        if (marker != null) marker.remove(install);
        deleteJournal(journal);
    }

    private static void recoverWithoutFamily(Path filesDir, Path install, String owner) throws IOException {
        for (TouchLayoutBackupData.Client family : TouchLayoutBackupData.Client.values()) {
            if (family == TouchLayoutBackupData.Client.FOREVER) continue;
            byte[] installId = installId(install, family);
            Path journal = journalPath(filesDir, installId);
            if (!Files.notExists(journal, LinkOption.NOFOLLOW_LINKS))
                discardMarkerlessJournal(install, journal, readJournal(journal, installId), owner);
        }
    }

    private static void discardMarkerlessJournal(Path install, Path journal, Journal pending, String owner) throws IOException {
        if (pending.owner == null || !pending.owner.equals(owner))
            throw new IOException("Cannot identify pending layout import");
        Marker.ensureAbsent(install);
        deleteJournal(journal);
    }

    private static void deleteJournal(Path journal) throws IOException {
        Files.delete(journal);
        forceDirectory(journal.getParent());
    }

    private static final class Journal {
        final String accountName;
        final List<JournalEntry> entries;
        final String token;
        final String owner;
        final UUID transaction;

        Journal(String accountName, List<JournalEntry> entries, String token, String owner, UUID transaction) {
            this.accountName = accountName;
            this.entries = entries;
            this.token = token;
            this.owner = owner;
            this.transaction = transaction;
        }
    }

    private static Journal readJournal(Path journal, byte[] installId) throws IOException {
        List<JournalEntry> entries = new ArrayList<>();
        MessageDigest digest = newDigest();
        try (DataInputStream input = new DataInputStream(new DigestInputStream(new BufferedInputStream(openJournal(journal)), digest))) {
            int magic = input.readInt();
            if ((magic != JOURNAL_MAGIC && magic != JOURNAL_MAGIC_V2 && magic != JOURNAL_MAGIC_V1)
                    || !Arrays.equals(readExactly(input, HASH_BYTES), installId))
                throw new IOException("Invalid layout import journal header");
            UUID transaction = magic == JOURNAL_MAGIC_V1 ? null : new UUID(input.readLong(), input.readLong());
            String owner = null;
            if (magic == JOURNAL_MAGIC) {
                owner = input.readUTF();
                requireOwner(owner);
                if (transaction.version() != 4 || transaction.variant() != 2)
                    throw new IOException("Invalid layout import journal transaction");
            }
            String accountName = input.readUTF();
            int count = input.readInt();
            if (count < 1 || count > MAX_CHANGES) throw new IOException("Invalid layout import journal entry count");
            Set<TouchLayoutBackupData.CharacterKey> characters = new HashSet<>();
            Set<String> targets = new HashSet<>();
            for (int i = 0; i < count; i++) {
                TouchLayoutBackupData.CharacterKey character = null;
                int scope = input.readUnsignedByte();
                if (scope == 1) character = new TouchLayoutBackupData.CharacterKey(input.readUTF(), input.readUTF());
                else if (scope != 0) throw new IOException("Invalid layout import journal entry scope");
                String relative = input.readUTF();
                int size = input.readInt();
                if (!characters.add(character) || !targets.add(relative) || size < -1
                        || size > TouchLayoutBackupData.MAX_SAVED_VARIABLES_BYTES)
                    throw new IOException("Invalid layout import journal entry");
                byte[] original = size == -1 ? null : readExactly(input, size);
                entries.add(new JournalEntry(character, relative, original, readExactly(input, HASH_BYTES)));
            }
            if (input.read() != -1) throw new IOException("Invalid trailing layout import journal data");
            return new Journal(accountName, entries, hex(digest.digest()), owner, transaction);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid layout import journal identity", invalid);
        }
    }

    private static InputStream openJournal(Path journal) throws IOException {
        if (!Files.isRegularFile(journal, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Invalid layout import journal");
        return Files.newInputStream(journal, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
    }

    private static String journalToken(Path journal) throws IOException {
        MessageDigest digest = newDigest();
        try (InputStream input = openJournal(journal)) {
            byte[] buffer = new byte[8192];
            long total = 0;
            int size;
            while ((size = input.read(buffer)) != -1) {
                total += size;
                if (total > MAX_JOURNAL_BYTES) throw new IOException("Layout import journal is too large");
                digest.update(buffer, 0, size);
            }
        }
        return hex(digest.digest());
    }

    private static byte[] readExactly(DataInputStream input, int size) throws IOException {
        byte[] bytes = new byte[size];
        input.readFully(bytes);
        return bytes;
    }

    private static final class JournalEntry {
        final TouchLayoutBackupData.CharacterKey character;
        final String relative;
        final byte[] original;
        final byte[] expectedHash;

        JournalEntry(TouchLayoutBackupData.CharacterKey character, String relative, byte[] original, byte[] expectedHash) {
            this.character = character;
            this.relative = relative;
            this.original = original;
            this.expectedHash = expectedHash;
        }

        boolean undo(Path target) throws IOException {
            byte[] current = readSettings(target);
            if (Arrays.equals(original, current)) {
                if (Files.isDirectory(target.getParent(), LinkOption.NOFOLLOW_LINKS)) forceDirectory(target.getParent());
                return true;
            }
            if (current == null) {
                requireRealDirectory(target.getParent());
                if (!Files.notExists(target, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Local SavedVariables file changed during recovery");
                return false;
            }
            if (!Arrays.equals(expectedHash, sha256(current))) return false;
            if (original != null) writeSettings(target, original, current);
            else {
                Files.delete(target);
                forceDirectory(target.getParent());
            }
            return true;
        }
    }

    private static Path findTarget(Path install, TouchLayoutBackupData.Client client, String accountName,
                                   TouchLayoutBackupData.CharacterKey character, String relative) throws IOException {
        if (!install.toRealPath().equals(install)) throw new IOException("Local installation path changed");
        Path account = exactDirectory(child(child(install, "WTF"), "Account"), accountName);
        Path base = character == null ? account : exactDirectory(exactDirectory(account, character.realm()), character.name());
        requireRealDirectory(base);
        Path target = settings(base, client);
        if (!install.relativize(target).toString().equals(relative))
            throw new IOException("Local SavedVariables path changed");
        Path parent = target.getParent();
        if (!Files.notExists(parent, LinkOption.NOFOLLOW_LINKS)) requireRealDirectory(parent);
        return target;
    }

    private static void requireRealDirectory(Path directory) throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS) || !directory.toRealPath().equals(directory))
            throw new IOException("Local SavedVariables directory changed");
    }

    private static Path exactDirectory(Path parent, String label) throws IOException {
        if (Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(parent)) {
                for (Path entry : entries) {
                    if (entry.getFileName().toString().equals(label) && !named(entry, "SavedVariables")
                            && Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) return entry;
                }
            }
        }
        throw new IOException("Local SavedVariables directory changed");
    }

    private static byte[] installId(Path install, TouchLayoutBackupData.Client client) {
        return sha256((client.name() + "\u0000" + install).getBytes(StandardCharsets.UTF_8));
    }

    private static Path journalPath(Path filesDir, byte[] installId) {
        return filesDir.resolve("touch-layout-" + hex(installId) + ".journal");
    }

    private static Path journalStaging(Path journal) {
        return journal.resolveSibling(journal.getFileName() + ".tmp");
    }

    private static byte[] sha256(byte[] bytes) {
        return newDigest().digest(bytes);
    }

    private static MessageDigest newDigest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException unavailable) { throw new AssertionError(unavailable); }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(Character.forDigit((value & 0xf0) >>> 4, 16));
            result.append(Character.forDigit(value & 0xf, 16));
        }
        return result.toString();
    }

    private static void writeSettings(Path target, byte[] contents, byte[] expectedCurrent) throws IOException {
        Path parent = target.getParent();
        if (Files.notExists(parent, LinkOption.NOFOLLOW_LINKS)) {
            requireRealDirectory(parent.getParent());
            Files.createDirectory(parent);
            forceDirectory(parent.getParent());
        }
        requireRealDirectory(parent);
        Path staging = Files.createTempFile(parent, ".imito-layout-", ".tmp");
        try {
            try (FileChannel output = FileChannel.open(staging, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                ByteBuffer data = ByteBuffer.wrap(contents);
                while (data.hasRemaining()) output.write(data);
                output.force(true);
            }
            requireRealDirectory(parent);
            if (!Arrays.equals(expectedCurrent, readSettings(target)))
                throw new IOException("Local SavedVariables changed while staging layout import");
            Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            forceDirectory(parent);
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    private static void forceDirectory(Path directory) throws IOException {
        // Android supports directory fsync. Windows cannot open directories with FileChannel.
        if (File.separatorChar == '\\') return;
        try (FileChannel channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        }
    }
}
