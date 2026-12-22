package com.nfsu2.androidevolved;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.system.ErrnoException;
import android.system.OsConstants;

import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/**
 * The player's copy of the game, prepared once in the app's own folder (Android/data/&lt;app&gt;/files/game):
 * from the folder of the game installed on a PC, a ZIP of it, or a disc image that holds it (DiscImage). Only what
 * the game reads is copied, in the chosen language plus English (the game falls back to it). Files already there
 * with the same size are kept, so a cut copy goes on where it stopped and saves and mods in the folder stay.
 * Every failure reaches the player as a {@link Refused} in their language that names the file and what to do.
 */
final class GameFiles {
    /** The SPEED2.EXE the game's code was translated from (PC 1.2, 4 800 512 bytes). */
    static final String EXE_SHA256 = "f9dd86c054878ce6276beb07c1fd61874f7a1e4bf1f241b084c65b73e24168a7";
    static final long EXE_SIZE = 4_800_512L;
    private static final String EXE = "speed2.exe", DONE = ".prepared";
    /** What the game cannot start without (game_data.h checks the same folders). */
    static final String[] FOLDERS = {"CARS", "CREDITS", "FRONTEND", "GLOBAL", "LANGUAGES", "MOVIES", "NIS", "SDATA",
            "SOUND", "SUBTITLES", "TRACKS"};

    /** A language of the game: its name in that language, the name the game uses and its LANGUAGES file. */
    static final class Language {
        final String label, guest, file;
        Language(String label, String guest, String file) { this.label = label; this.guest = guest; this.file = file; }
    }

    static final Language[] LANGUAGES = {
        new Language("English", "English UK", "English"), new Language("Español", "Spanish", "Spanish"),
        new Language("Français", "French", "French"), new Language("Deutsch", "German", "German"),
        new Language("Italiano", "Italian", "Italian"), new Language("Nederlands", "Dutch", "Dutch"),
        new Language("Svenska", "Swedish", "Swedish"), new Language("Dansk", "Danish", "Danish"),
        new Language("日本語", "Japanese", "Japanese"), new Language("한국어", "Korean", "Korean"),
        new Language("繁體中文", "Chinese (Traditional)", "Chinese"), new Language("ไทย", "Thai", "Thailand")
    };

    /** Why a copy cannot be used, in words for the player. */
    static final class Refused extends IOException {
        Refused(String message) { super(message); }
        Refused(String message, Throwable cause) { super(message, cause); }
    }

    interface Progress { void update(long done, long total); }

    /** Which files of the game folder a copy takes, by their path in it. */
    private interface Pick { boolean take(String path); }

    /** The whole game in a language (a preparation), or one file added to the prepared game. */
    private static final class Job {
        final Pick pick;
        final boolean whole;
        /** For one file: its path in the game folder as the game names it, whatever the copy's capitals. */
        final String into;
        int taken;
        Job(Pick pick, boolean whole, String into) { this.pick = pick; this.whole = whole; this.into = into; }
        String target(String path) { return into != null ? into : path; }
    }

    private GameFiles() {}

    static File root(Context context) {
        File base = context.getExternalFilesDir(null);
        return new File(base != null ? base : context.getFilesDir(), "game");
    }

    static boolean ready(Context context) {
        File root = root(context);
        return new File(root, DONE).isFile() && new File(root, "SPEED2.EXE").isFile();
    }

    /** Marks the prepared game as not ready, so the launcher offers to prepare it again (the files stay). */
    static void unprepare(Context context) throws IOException {
        File done = new File(root(context), DONE);
        if (done.exists() && !done.delete()) throw new Refused(context.getString(R.string.err_delete, done.getPath()));
    }

    static Language language(String guest) {
        for (Language language : LANGUAGES) if (language.guest.equals(guest)) return language;
        return LANGUAGES[0];
    }

    /** The languages whose file is in the prepared game. */
    static List<Language> installed(Context context) {
        List<Language> found = new ArrayList<>();
        for (Language language : LANGUAGES)
            if (new File(root(context), "LANGUAGES/" + language.file + ".bin").isFile()) found.add(language);
        return found;
    }

    /** The chosen language when its file is missing from the prepared game (the rest is there), else null. */
    static Language missingLanguage(Context context, String guestLanguage) {
        Language language = language(guestLanguage);
        String problem = problem(context, guestLanguage);
        return problem != null && problem.equals(missingText(context, language)) ? language : null;
    }

    static String languagePath(Language language) { return "LANGUAGES/" + language.file + ".bin"; }

    private static String missingText(Context context, Language language) {
        return context.getString(R.string.verify_missing_language, language.label, languagePath(language));
    }

    /**
     * What keeps the prepared game from starting, in the player's words, or null: the same checks as
     * checkGameData() in game_data.h, made before the game opens so it never ends in a black screen.
     */
    static String problem(Context context, String guestLanguage) {
        File root = root(context), exe = new File(root, "SPEED2.EXE");
        if (!exe.isFile()) return context.getString(R.string.verify_missing_exe, exe.getPath());
        if (!exe.canRead()) return context.getString(R.string.verify_unreadable, exe.getPath());
        if (exe.length() != EXE_SIZE) return context.getString(R.string.verify_bad_size, String.valueOf(exe.length()));
        for (String folder : FOLDERS) {
            String[] entries = new File(root, folder).list();
            if (entries == null || entries.length == 0) return context.getString(R.string.verify_missing_folder, folder);
        }
        Language language = language(guestLanguage);
        if (!new File(root, languagePath(language)).isFile()) return missingText(context, language);
        return null;
    }

    /** False for what the game never reads: the other languages and the PC's own files (icons, shortcuts,
     *  uninstaller, the profile left by an earlier build of this port). */
    static boolean wanted(String path, Language language) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.startsWith("pgo/")) return false;
        if (!lower.contains("/")) {
            if (lower.endsWith(".ico") || lower.endsWith(".bat") || lower.endsWith(".lnk") || lower.endsWith(".url")
                    || lower.startsWith("unins")) return false;
        }
        if (lower.startsWith("languages/") && lower.endsWith(".bin")) {
            String name = lower.substring("languages/".length(), lower.length() - 4);
            for (Language other : LANGUAGES)
                if (other.file.toLowerCase(Locale.ROOT).equals(name))
                    return other == language || other == LANGUAGES[0];
        }
        return true;
    }

    // ---- A file to copy, from any source ----------------------------------------------------------------

    private interface Opener { InputStream open(Item item) throws IOException; }

    private static final class Item {
        /** Path in the game folder, and the source's own name for it (for messages). */
        final String path, shown;
        final long size;
        final Object handle;
        Item(String path, String shown, long size, Object handle) { this.path = path; this.shown = shown; this.size = size; this.handle = handle; }
    }

    /** Checks SPEED2.EXE, then copies what the job takes, keeping what is already there with the same size. */
    private static void copy(Context context, List<Item> items, Opener opener, Job job, Progress progress) throws IOException {
        Item exe = null;
        long total = 0;
        for (Item item : items) {
            if (item.path.equalsIgnoreCase("SPEED2.EXE")) exe = item;
            if (job.pick.take(item.path)) total += item.size;
        }
        if (exe == null) throw new Refused(context.getString(R.string.setup_no_exe));
        try (InputStream input = opener.open(exe)) { checkExe(context, input, exe); }
        File root = prepareRoot(context, total, job.whole);
        long done = 0;
        for (Item item : items) {
            if (!job.pick.take(item.path)) continue;
            job.taken++;
            File target = new File(root, job.target(item.path));
            if (!(target.isFile() && target.length() == item.size)) {
                InputStream input;
                try { input = opener.open(item); }
                catch (Refused refused) { throw refused; }
                catch (IOException | RuntimeException error) { throw readFailure(context, item.shown, error); }
                try (InputStream source = input) { write(context, source, target, item.shown, item.size); }
            }
            done += item.size;
            progress.update(done, total);
        }
        if (job.whole) finish(context, root);
    }

    // ---- From a folder ---------------------------------------------------------------------------------

    /** Copies the game from a folder picked with Android's folder picker (the game folder or one above it). */
    static void fromFolder(Context context, Uri tree, Language language, Progress progress) throws IOException {
        fromFolder(context, tree, prepare(language), progress);
    }

    private static Job prepare(Language language) { return new Job(path -> wanted(path, language), true, null); }

    /**
     * Adds the file of {@code language} to the prepared game from the player's copy (a folder or, {@code file}, a ZIP or
     * disc image), touching nothing else. Refused, with the reason, if that copy does not have it.
     */
    static void addLanguage(Context context, Uri source, boolean file, Language language, Progress progress) throws IOException {
        if (!ready(context)) throw new Refused(context.getString(R.string.language_not_prepared));
        String path = languagePath(language);
        Job job = new Job(path::equalsIgnoreCase, false, path);
        if (file) fromFile(context, source, job, progress);
        else fromFolder(context, source, job, progress);
        if (job.taken == 0)
            throw new Refused(context.getString(R.string.language_not_in_copy, language.label, path, sourceName(context, source, file)));
        if (!new File(root(context), path).isFile()) throw new Refused(context.getString(R.string.err_open, new File(root(context), path).getPath()));
    }

    /** The name of the player's copy, for messages. */
    static String sourceName(Context context, Uri source, boolean file) {
        if (file) return displayName(context.getContentResolver(), source);
        try {
            String id = DocumentsContract.getTreeDocumentId(source);
            return id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        } catch (RuntimeException notATree) {
            return source.toString();
        }
    }

    private static void fromFolder(Context context, Uri tree, Job job, Progress progress) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        String top = DocumentsContract.getTreeDocumentId(tree);
        String[] game = findGame(context, resolver, tree, top, "", 2);
        if (game == null) throw new Refused(context.getString(R.string.setup_no_exe) + installerHint(context, resolver, tree, top));
        List<Item> items = new ArrayList<>();
        list(context, resolver, tree, game[0], "", game[1], items);
        copy(context, items, item -> open(context, resolver, DocumentsContract.buildDocumentUriUsingTree(tree, (String) item.handle), item.shown),
                job, progress);
    }

    /** {document id, shown path} of the folder that holds SPEED2.EXE, or null. */
    private static String[] findGame(Context context, ContentResolver resolver, Uri tree, String id, String shown, int depth) throws Refused {
        List<String[]> children = children(context, resolver, tree, id, shown);
        for (String[] child : children) if (child[1].equalsIgnoreCase(EXE) && !isFolder(child)) return new String[] {id, shown};
        if (depth == 0) return null;
        for (String[] child : children) {
            if (!isFolder(child)) continue;
            String[] found = findGame(context, resolver, tree, child[0], shown + child[1] + "/", depth - 1);
            if (found != null) return found;
        }
        return null;
    }

    /** What the folder holds instead of the game, when it is an installer (a copied disc). */
    private static String installerHint(Context context, ContentResolver resolver, Uri tree, String top) {
        try {
            Map<String, String> ids = new HashMap<>();
            List<String> paths = new ArrayList<>();
            for (String[] child : children(context, resolver, tree, top, "")) {
                if (isFolder(child)) continue;
                paths.add(child[1]); ids.put(child[1], child[0]);
            }
            CopyFormats.Found found = CopyFormats.installer(paths, path -> {
                try (InputStream input = open(context, resolver, DocumentsContract.buildDocumentUriUsingTree(tree, ids.get(path)), path)) {
                    return head(input, 8);
                }
            });
            return found == null ? "" : "\n\n" + installerText(context, found);
        } catch (IOException error) {
            // Only a hint added to the main message; the reason it could not be given goes with it.
            return "\n\n(" + explain(context, error) + ")";
        }
    }

    private static void list(Context context, ContentResolver resolver, Uri tree, String id, String prefix, String shown, List<Item> out) throws Refused {
        for (String[] child : children(context, resolver, tree, id, shown + prefix)) {
            String path = prefix + child[1];
            if (isFolder(child)) list(context, resolver, tree, child[0], path + "/", shown, out);
            else out.add(new Item(path, shown + path, Long.parseLong(child[3]), child[0]));
        }
    }

    private static boolean isFolder(String[] child) { return DocumentsContract.Document.MIME_TYPE_DIR.equals(child[2]); }

    /** {id, name, MIME type, size} of each child of a folder. */
    private static List<String[]> children(Context context, ContentResolver resolver, Uri tree, String id, String shown) throws Refused {
        List<String[]> out = new ArrayList<>();
        String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE};
        try (Cursor cursor = resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)) {
            if (cursor == null) throw new Refused(context.getString(R.string.err_list_folder, shown.isEmpty() ? "/" : shown, "null cursor"));
            while (cursor.moveToNext())
                out.add(new String[] {cursor.getString(0), cursor.getString(1), cursor.getString(2),
                        String.valueOf(cursor.isNull(3) ? 0 : cursor.getLong(3))});
        } catch (RuntimeException error) {
            throw new Refused(context.getString(R.string.err_list_folder, shown.isEmpty() ? "/" : shown, explain(context, error)), error);
        }
        return out;
    }

    private static InputStream open(Context context, ContentResolver resolver, Uri uri, String shown) throws IOException {
        InputStream input;
        try { input = resolver.openInputStream(uri); }
        catch (IOException | RuntimeException error) { throw readFailure(context, shown, error); }
        if (input == null) throw new Refused(context.getString(R.string.err_open, shown));
        return input;
    }

    // ---- From a file: ZIP or disc image -----------------------------------------------------------------

    /** Copies the game from a picked file, told by its content: a ZIP of the game folder, or a disc image. */
    static void fromFile(Context context, Uri file, Language language, Progress progress) throws IOException {
        fromFile(context, file, prepare(language), progress);
    }

    private static void fromFile(Context context, Uri file, Job job, Progress progress) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        String name = displayName(resolver, file);
        byte[] head;
        try (InputStream input = open(context, resolver, file, name)) { head = head(input, 64); }
        catch (Refused refused) { throw refused; }
        catch (IOException error) { throw readFailure(context, name, error); }
        if (head.length == 0) throw new Refused(context.getString(R.string.format_empty, name));
        switch (CopyFormats.sniff(head, name)) {
            case ZIP: fromZipAnyNames(context, file, name, job, progress); return;
            case RAR: throw new Refused(context.getString(R.string.format_archive, name, "RAR"));
            case SEVEN_ZIP: throw new Refused(context.getString(R.string.format_archive, name, "7-Zip"));
            case GZIP: throw new Refused(context.getString(R.string.format_archive, name, "gzip / tar.gz"));
            case MS_CAB: case INSTALLSHIELD: case MSI: case INNO:
                throw new Refused(context.getString(R.string.format_installer_file, name));
            case PROGRAM: throw new Refused(context.getString(R.string.format_program, name));
            case DISC_DESCRIPTOR: throw new Refused(context.getString(R.string.format_descriptor, name));
            default: fromDisc(context, file, name, head, job, progress);
        }
    }

    private static String displayName(ContentResolver resolver, Uri uri) {
        try (Cursor cursor = resolver.query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getString(0);
        } catch (RuntimeException ignored) {
            // Only the name shown in messages: the Uri's last part stands in for it.
        }
        String last = uri.getLastPathSegment();
        return last != null ? last : uri.toString();
    }

    private static byte[] head(InputStream input, int count) throws IOException {
        byte[] data = new byte[count];
        int at = 0;
        for (int read; at < count && (read = input.read(data, at, count - at)) > 0; ) at += read;
        return java.util.Arrays.copyOf(data, at);
    }

    /** A ZIP made on Windows may name its files in the old DOS code page instead of UTF-8: then it is read again so. */
    private static void fromZipAnyNames(Context context, Uri zip, String name, Job job, Progress progress) throws IOException {
        try {
            fromZip(context, zip, name, StandardCharsets.UTF_8, job, progress);
        } catch (Refused refused) {
            if (!(refused.getCause() instanceof IllegalArgumentException)) throw refused;
            Charset dos;
            try { dos = Charset.forName("IBM437"); } catch (RuntimeException unsupported) { throw refused; }
            fromZip(context, zip, name, dos, job, progress);
        }
    }

    /** Copies the game from a ZIP of the game folder: one pass to find SPEED2.EXE and check it, one to copy. */
    private static void fromZip(Context context, Uri zip, String name, Charset names, Job job, Progress progress) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        String prefix = null;
        List<ZipEntry> entries = new ArrayList<>();
        List<String> images = new ArrayList<>(), paths = new ArrayList<>();
        Map<String, byte[]> heads = new HashMap<>();
        try (ZipInputStream input = new ZipInputStream(open(context, resolver, zip, name), names)) {
            for (ZipEntry entry; (entry = input.getNextEntry()) != null; ) {
                if (entry.isDirectory()) continue;
                String path = entry.getName().replace('\\', '/');
                String lower = path.toLowerCase(Locale.ROOT);
                if (prefix == null && (lower.equals(EXE) || lower.endsWith("/" + EXE))) {
                    prefix = path.substring(0, path.length() - EXE.length());
                    checkExe(context, input, new Item(path, name + ": " + path, entry.getSize(), null));
                } else if (CopyFormats.telling(path)) {
                    heads.put(path, head(input, 8));
                }
                // The sizes are read after the loop: a ZIP made while streaming says them after each file's data.
                entries.add(entry);
                paths.add(path);
            }
        } catch (Refused refused) { throw refused; }
        catch (IOException | RuntimeException error) { throw zipFailure(context, name, error); }
        if (prefix == null) {
            CopyFormats.Found found = CopyFormats.installer(paths, path -> heads.containsKey(path) ? heads.get(path) : new byte[0]);
            if (found != null) throw new Refused(context.getString(R.string.zip_installer, name, installerText(context, found)));
            for (ZipEntry entry : entries) if (CopyFormats.image(entry.getName(), entry.getSize())) images.add(entry.getName());
            if (!images.isEmpty()) throw new Refused(context.getString(R.string.zip_holds_image, name, String.join(", ", images)));
            throw new Refused(context.getString(R.string.setup_no_exe));
        }
        long total = 0;
        for (ZipEntry entry : entries) {
            String path = entry.getName().replace('\\', '/');
            if (path.startsWith(prefix) && job.pick.take(path.substring(prefix.length()))) total += Math.max(0, entry.getSize());
        }
        File root = prepareRoot(context, total, job.whole);
        long done = 0;
        String current = name;
        try (ZipInputStream input = new ZipInputStream(open(context, resolver, zip, name), names)) {
            for (ZipEntry entry; (entry = input.getNextEntry()) != null; ) {
                String path = entry.getName().replace('\\', '/');
                if (entry.isDirectory() || !path.startsWith(prefix)) continue;
                String inGame = path.substring(prefix.length());
                // A path that climbs out of the game folder is never written (a crafted ZIP could reach other files).
                if (inGame.contains("..") || !job.pick.take(inGame)) continue;
                job.taken++;
                current = name + ": " + path;
                File target = new File(root, job.target(inGame));
                if (!(target.isFile() && target.length() == entry.getSize())) write(context, input, target, current, entry.getSize());
                done += Math.max(0, entry.getSize());
                progress.update(done, total);
            }
        } catch (Refused refused) { throw refused; }
        catch (IOException | RuntimeException error) { throw zipFailure(context, current, error); }
        if (job.whole) finish(context, root);
    }

    private static Refused zipFailure(Context context, String shown, Throwable error) {
        if (error instanceof ZipException || error instanceof IllegalArgumentException)
            return new Refused(context.getString(R.string.zip_bad, shown, String.valueOf(error.getMessage())), error);
        return readFailure(context, shown, error);
    }

    /** Copies the game from a disc image (DiscImage): one with the game folder in it, as made from an installed game. */
    private static void fromDisc(Context context, Uri file, String name, byte[] head, Job job, Progress progress) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        ParcelFileDescriptor descriptor;
        try { descriptor = resolver.openFileDescriptor(file, "r"); }
        catch (IOException | RuntimeException error) { throw readFailure(context, name, error); }
        if (descriptor == null) throw new Refused(context.getString(R.string.err_open, name));
        long size = descriptor.getStatSize();
        try (ParcelFileDescriptor owned = descriptor; FileInputStream stream = new FileInputStream(owned.getFileDescriptor());
             FileChannel channel = stream.getChannel()) {
            // A cloud provider may hand over a pipe: a disc image needs to jump around in the file.
            if (size < 0) throw new Refused(context.getString(R.string.disc_not_seekable, name));
            DiscImage disc = new DiscImage(channel);
            android.util.Log.i("NFSU2", "Disc image " + name + ": " + disc.format + ", " + disc.files().size() + " files");
            List<String> paths = new ArrayList<>();
            Map<String, DiscImage.Entry> byPath = new HashMap<>();
            for (DiscImage.Entry entry : disc.files()) { paths.add(entry.path); byPath.put(entry.path, entry); }
            String game = CopyFormats.gameFolder(paths);
            if (game == null) {
                CopyFormats.Found found = CopyFormats.installer(paths, path -> disc.head(byPath.get(path), 8));
                if (found != null) throw new Refused(context.getString(R.string.disc_installer, name, installerText(context, found)));
                String console = CopyFormats.console(paths);
                if (console != null) throw new Refused(context.getString(R.string.disc_console, name, console));
                throw new Refused(context.getString(R.string.disc_no_game, name, CopyFormats.top(paths)));
            }
            List<Item> items = new ArrayList<>();
            for (DiscImage.Entry entry : disc.files())
                if (entry.path.startsWith(game))
                    items.add(new Item(entry.path.substring(game.length()), name + ": " + entry.path, entry.size, entry));
            copy(context, items, item -> disc.open((DiscImage.Entry) item.handle), job, progress);
        } catch (DiscImage.Failure failure) {
            throw discFailure(context, name, head, failure, size);
        } catch (Refused refused) {
            throw refused;
        } catch (IOException | RuntimeException error) {
            throw readFailure(context, name, error);
        }
    }

    private static Refused discFailure(Context context, String name, byte[] head, DiscImage.Failure failure, long size) {
        switch (failure.problem) {
            case NOT_A_DISC:
                return new Refused(context.getString(R.string.format_unknown, name, CopyFormats.hex(head, 8)), failure);
            case CUT:
                return new Refused(context.getString(R.string.disc_cut, name, failure.detail, gigabytes(size)), failure);
            case UDF_VIRTUAL:
                return new Refused(context.getString(R.string.disc_udf_virtual, name), failure);
            default:
                return new Refused(context.getString(R.string.disc_damaged, name, failure.detail), failure);
        }
    }

    private static String installerText(Context context, CopyFormats.Found found) {
        int kind;
        switch (found.kind) {
            case INSTALLSHIELD: kind = R.string.installer_installshield; break;
            case INNO: kind = R.string.installer_inno; break;
            case MS_CAB: kind = R.string.installer_cab; break;
            case MSI: kind = R.string.installer_msi; break;
            default: kind = R.string.installer_setup;
        }
        return context.getString(R.string.installer_found, context.getString(kind), String.join(", ", found.files));
    }

    // ---- Shared ----------------------------------------------------------------------------------------

    private static void checkExe(Context context, InputStream input, Item exe) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            long size = 0;
            try {
                for (int read; (read = input.read(buffer)) > 0; ) { digest.update(buffer, 0, read); size += read; }
            } catch (IOException | RuntimeException error) { throw readFailure(context, exe.shown, error); }
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b));
            if (!EXE_SHA256.equals(hex.toString()))
                throw new Refused(context.getString(R.string.setup_wrong_exe, String.valueOf(size), hex.substring(0, 12)));
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IOException(impossible); }
    }

    /** The game folder, with room for {@code total} bytes; for a whole preparation, marked as not ready until it ends. */
    private static File prepareRoot(Context context, long total, boolean whole) throws IOException {
        File root = root(context);
        if (!root.isDirectory() && !root.mkdirs()) throw new Refused(context.getString(R.string.err_create_folder, root.getPath(), folderReason(context, root)));
        File done = new File(root, DONE);
        if (whole && done.exists() && !done.delete()) throw new Refused(context.getString(R.string.err_delete, done.getPath()));
        long free = root.getUsableSpace();
        if (free < total)
            throw new Refused(context.getString(R.string.setup_no_space, gigabytes(total), gigabytes(free)));
        return root;
    }

    static String gigabytes(long bytes) { return String.format(Locale.getDefault(), "%.1f GB", bytes / 1e9); }

    private static void write(Context context, InputStream input, File target, String shown, long expected) throws IOException {
        File folder = target.getParentFile();
        if (folder != null && !folder.isDirectory() && !folder.mkdirs())
            throw new Refused(context.getString(R.string.err_create_folder, folder.getPath(), folderReason(context, folder)));
        File part = new File(target.getPath() + ".part");
        long copied = 0;
        try (OutputStream output = new FileOutputStream(part)) {
            byte[] buffer = new byte[1 << 16];
            while (true) {
                int read;
                try { read = input.read(buffer); }
                catch (IOException | RuntimeException error) { throw readFailure(context, shown, error); }
                if (read < 0) break;
                try { output.write(buffer, 0, read); }
                catch (IOException error) { throw writeFailure(context, target, error); }
                copied += read;
            }
        } catch (Refused refused) {
            throw refused;
        } catch (IOException error) {
            throw writeFailure(context, target, error);
        }
        if (expected >= 0 && copied != expected)
            throw new Refused(context.getString(R.string.err_short, shown, String.valueOf(copied), String.valueOf(expected)));
        if (!part.renameTo(target)) throw new Refused(context.getString(R.string.err_rename, part.getPath(), target.getName()));
    }

    private static void finish(Context context, File root) throws IOException {
        StringBuilder missing = new StringBuilder();
        for (String folder : FOLDERS)
            if (!new File(root, folder).isDirectory()) missing.append(missing.length() == 0 ? "" : ", ").append(folder);
        if (missing.length() > 0) throw new Refused(context.getString(R.string.setup_missing_folders, missing));
        File done = new File(root, DONE);
        try (OutputStream output = new FileOutputStream(done)) { output.write('1'); }
        catch (IOException error) { throw writeFailure(context, done, error); }
    }

    // ---- Errors in the player's words -------------------------------------------------------------------

    private static Refused readFailure(Context context, String shown, Throwable error) {
        if (error instanceof Refused) return (Refused) error;
        if (error instanceof SecurityException)
            return new Refused(context.getString(R.string.err_permission_read, shown, String.valueOf(error.getMessage())), error);
        return new Refused(context.getString(R.string.err_read, shown, explain(context, error)), error);
    }

    private static Refused writeFailure(Context context, File target, Throwable error) {
        if (errno(error) == OsConstants.ENOSPC || String.valueOf(error.getMessage()).contains("ENOSPC"))
            return new Refused(context.getString(R.string.err_no_space_writing, target.getName(), gigabytes(target.getUsableSpace())), error);
        return new Refused(context.getString(R.string.err_write, target.getPath(), explain(context, error)), error);
    }

    /** Why a folder could not be made: a file in its place, no space or no permission. */
    private static String folderReason(Context context, File folder) {
        if (folder.isFile()) return context.getString(R.string.cause_file_in_the_way);
        File parent = folder.getParentFile();
        if (parent != null && parent.isDirectory() && parent.getUsableSpace() == 0) return context.getString(R.string.cause_no_space);
        return context.getString(R.string.cause_unknown_folder);
    }

    private static int errno(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause())
            if (cause instanceof ErrnoException) return ((ErrnoException) cause).errno;
        return 0;
    }

    /** The cause of an I/O error in the player's words, with Android's own text after it. */
    static String explain(Context context, Throwable error) {
        if (error instanceof Refused) return error.getMessage();
        String text = String.valueOf(error.getMessage());
        int errno = errno(error);
        int cause = 0;
        if (errno == OsConstants.ENOSPC || text.contains("ENOSPC")) cause = R.string.cause_no_space;
        else if (errno == OsConstants.EACCES || errno == OsConstants.EPERM || text.contains("EACCES") || text.contains("EPERM")) cause = R.string.cause_permission;
        else if (errno == OsConstants.EROFS || text.contains("EROFS")) cause = R.string.cause_read_only;
        else if (errno == OsConstants.EIO || text.contains("EIO")) cause = R.string.cause_io;
        else if (errno == OsConstants.ENOENT || text.contains("ENOENT") || error instanceof FileNotFoundException) cause = R.string.cause_gone;
        else if (error instanceof EOFException) cause = R.string.cause_cut;
        String detail = error.getClass().getSimpleName() + (error.getMessage() == null ? "" : ": " + error.getMessage());
        return cause == 0 ? detail : context.getString(cause) + " (" + detail + ")";
    }
}
