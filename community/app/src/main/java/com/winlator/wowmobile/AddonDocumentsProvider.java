package com.winlator.wowmobile;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsProvider;
import android.webkit.MimeTypeMap;
import com.winlator.R;
import com.winlator.wowmobile.official.ForeverStorage;
import java.io.*;
import java.util.*;

/** SAF access to Forever addons only. Login, account and runtime files are not exposed. */
public final class AddonDocumentsProvider extends DocumentsProvider {
    private static final String ROOT = "forever", PREFIX = "forever:";
    private static final String[] ROOT_COLUMNS = {"root_id", "document_id", "title", "summary", "flags", "icon", "mime_types"};
    private static final String[] DOC_COLUMNS = {"document_id", "_display_name", "mime_type", "flags", "_size", "last_modified"};
    private ForeverStorage writerLock;
    private int writers;

    @Override public boolean onCreate() { return true; }
    private AddonFiles files() throws IOException {
        if (!ForeverStorage.hasGameFiles(getContext().getFilesDir())) throw new IOException("Install WoW Forever first.");
        File game = ForeverStorage.gameFolder(getContext().getFilesDir().getCanonicalFile());
        // ForeverStorage resolves only our validated external association.
        // AddonFiles retains its separate no-escape checks below Interface/AddOns.
        if (!game.getAbsoluteFile().equals(game.getCanonicalFile())) throw new IOException("Linked game folders are not exposed.");
        return new AddonFiles(game);
    }
    private static String relative(String id) throws IOException {
        if (id == null || !id.startsWith(PREFIX)) throw new IOException("Unknown addon document.");
        return id.substring(PREFIX.length());
    }
    private static FileNotFoundException unavailable(IOException error) {
        return new FileNotFoundException(error.getMessage());
    }
    private synchronized AutoCloseable writeSession() throws IOException {
        if (writerLock == null) writerLock = ForeverStorage.acquire(getContext().getFilesDir());
        writers++;
        return () -> releaseWriter();
    }
    private synchronized void releaseWriter() throws IOException {
        if (--writers == 0) {
            ForeverStorage lock = writerLock; writerLock = null; lock.close();
        }
    }
    private void changed() {
        String authority = getContext().getPackageName() + ".addons";
        getContext().getContentResolver().notifyChange(android.net.Uri.parse("content://" + authority), null);
    }
    @Override public Cursor queryRoots(String[] projection) {
        MatrixCursor out = new MatrixCursor(projection == null ? ROOT_COLUMNS : projection);
        if (ForeverStorage.hasGameFiles(getContext().getFilesDir())) {
            MatrixCursor.RowBuilder row = out.newRow();
            put(row, out, "root_id", ROOT); put(row, out, "document_id", PREFIX);
            put(row, out, "title", "WoW Imito"); put(row, out, "summary", "Forever add-ons");
            put(row, out, "mime_types", "*/*"); put(row, out, "icon", R.mipmap.ic_wrathrt_launcher);
            put(row, out, "flags", DocumentsContract.Root.FLAG_LOCAL_ONLY | DocumentsContract.Root.FLAG_SUPPORTS_CREATE | DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD);
        }
        return out;
    }
    private static void put(MatrixCursor.RowBuilder row, MatrixCursor cursor, String column, Object value) {
        if (cursor.getColumnIndex(column) >= 0) row.add(column, value);
    }
    private static String mime(File file) {
        if (file.isDirectory()) return DocumentsContract.Document.MIME_TYPE_DIR;
        String name = file.getName(); int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (Arrays.asList("lua", "toc", "xml", "txt", "md").contains(extension)) return "text/plain";
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return type == null ? "application/octet-stream" : type;
    }
    private void include(MatrixCursor out, AddonFiles store, String path) throws IOException {
        File file = store.resolve(path);
        if (!file.exists()) throw new FileNotFoundException("Addon file is missing.");
        boolean editable = AddonFiles.writable(path);
        int flags = editable ? DocumentsContract.Document.FLAG_SUPPORTS_DELETE | DocumentsContract.Document.FLAG_SUPPORTS_RENAME : 0;
        if (file.isDirectory()) {
            if (path.isEmpty() || editable) flags |= DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE;
        } else if (editable) flags |= DocumentsContract.Document.FLAG_SUPPORTS_WRITE;
        MatrixCursor.RowBuilder row = out.newRow();
        put(row, out, "document_id", PREFIX + path); put(row, out, "_display_name", path.isEmpty() ? "Forever add-ons" : file.getName());
        put(row, out, "mime_type", mime(file)); put(row, out, "flags", flags);
        put(row, out, "_size", file.isFile() ? file.length() : null); put(row, out, "last_modified", file.lastModified());
    }
    @Override public Cursor queryDocument(String id, String[] projection) throws FileNotFoundException {
        MatrixCursor out = new MatrixCursor(projection == null ? DOC_COLUMNS : projection);
        try { include(out, files(), relative(id)); return out; }
        catch (IOException error) { throw unavailable(error); }
    }
    @Override public Cursor queryChildDocuments(String id, String[] projection, String sortOrder) throws FileNotFoundException {
        MatrixCursor out = new MatrixCursor(projection == null ? DOC_COLUMNS : projection);
        try {
            AddonFiles store = files(); File folder = store.resolve(relative(id));
            File[] children = folder.listFiles();
            if (children == null) throw new IOException("Addon folder is unavailable.");
            Arrays.sort(children, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
            for (File child : children) {
                if (child.getName().startsWith(".") || java.nio.file.Files.isSymbolicLink(child.toPath())) continue;
                include(out, store, store.relative(child));
            }
            out.setNotificationUri(getContext().getContentResolver(), DocumentsContract.buildChildDocumentsUri(getContext().getPackageName()+".addons", id));
            return out;
        } catch (IOException error) { throw unavailable(error); }
    }
    @Override public boolean isChildDocument(String parent, String child) {
        try {
            AddonFiles store = files(); java.nio.file.Path p = store.resolve(relative(parent)).toPath(), c = store.resolve(relative(child)).toPath();
            return !p.equals(c) && c.startsWith(p);
        } catch (IOException invalid) { return false; }
    }
    @Override public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal) throws FileNotFoundException {
        AutoCloseable lease = null;
        try {
            if (signal != null) signal.throwIfCanceled();
            String path = relative(id); boolean writing = mode.contains("w");
            if (writing && !AddonFiles.writable(path)) throw new IOException("WoW Imito's control addons are read-only.");
            if (writing) lease = writeSession();
            File file = files().resolve(path);
            if (!file.isFile()) throw new IOException("Addon file is missing.");
            if (!writing) return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode));
            AutoCloseable owned = lease;
            ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode), new Handler(Looper.getMainLooper()), error -> {
                try { owned.close(); } catch (Exception ignored) { }
                changed();
            });
            lease = null; return descriptor;
        } catch (IOException error) { throw unavailable(error); }
        finally { if (lease != null) try { lease.close(); } catch (Exception ignored) { } }
    }
    @Override public String createDocument(String parent, String mime, String name) throws FileNotFoundException {
        try (AutoCloseable ignored = writeSession()) {
            AddonFiles store = files(); File result = store.create(relative(parent), name, DocumentsContract.Document.MIME_TYPE_DIR.equals(mime));
            changed(); return PREFIX + store.relative(result);
        } catch (Exception error) { throw new FileNotFoundException(error.getMessage()); }
    }
    @Override public String renameDocument(String id, String name) throws FileNotFoundException {
        try (AutoCloseable ignored = writeSession()) {
            AddonFiles store = files(); File result = store.rename(relative(id), name);
            changed(); return PREFIX + store.relative(result);
        } catch (Exception error) { throw new FileNotFoundException(error.getMessage()); }
    }
    @Override public void deleteDocument(String id) throws FileNotFoundException {
        try (AutoCloseable ignored = writeSession()) { files().delete(relative(id)); changed(); }
        catch (Exception error) { throw new FileNotFoundException(error.getMessage()); }
    }
}
