package com.nfsu2.androidevolved;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The player's copy of the game, prepared once in the app's own folder (Android/data/&lt;app&gt;/files/game):
 * from the folder of the game installed on a PC, or a ZIP of it. Only what the game reads is copied, in the
 * chosen language plus English (the game falls back to it). Files already there with the same size are kept,
 * so a cut copy goes on where it stopped and saves and mods in the folder stay.
 */
final class GameFiles {
    /** The SPEED2.EXE the game's code was translated from (PC 1.2, 4 800 512 bytes). */
    static final String EXE_SHA256 = "f9dd86c054878ce6276beb07c1fd61874f7a1e4bf1f241b084c65b73e24168a7";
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
    }

    interface Progress { void update(long done, long total); }

    private GameFiles() {}

    static File root(Context context) {
        File base = context.getExternalFilesDir(null);
        return new File(base != null ? base : context.getFilesDir(), "game");
    }

    static boolean ready(Context context) {
        File root = root(context);
        return new File(root, DONE).isFile() && new File(root, "SPEED2.EXE").isFile();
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

    // ---- From a folder ---------------------------------------------------------------------------------

    private static final class Entry {
        final String path, id;
        final long size;
        Entry(String path, String id, long size) { this.path = path; this.id = id; this.size = size; }
    }

    /** Copies the game from a folder picked with Android's folder picker (the game folder or the one above it). */
    static void fromFolder(Context context, Uri tree, Language language, Progress progress) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        String top = DocumentsContract.getTreeDocumentId(tree);
        String gameId = findGame(resolver, tree, top, 2);
        if (gameId == null) throw new Refused(context.getString(R.string.setup_no_exe));
        List<Entry> files = new ArrayList<>();
        list(resolver, tree, gameId, "", files);
        Entry exe = null;
        long total = 0;
        for (Entry file : files) {
            if (file.path.equalsIgnoreCase("SPEED2.EXE")) exe = file;
            if (wanted(file.path, language)) total += file.size;
        }
        if (exe == null) throw new Refused(context.getString(R.string.setup_no_exe));
        try (InputStream input = resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, exe.id))) {
            checkExe(context, input);
        }
        File root = prepareRoot(context, total);
        long done = 0;
        for (Entry file : files) {
            if (!wanted(file.path, language)) continue;
            File target = new File(root, file.path);
            if (!(target.isFile() && target.length() == file.size)) {
                try (InputStream input = resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, file.id))) {
                    write(input, target);
                }
            }
            done += file.size;
            progress.update(done, total);
        }
        finish(context, root);
    }

    private static String findGame(ContentResolver resolver, Uri tree, String id, int depth) {
        List<String[]> children = children(resolver, tree, id);
        for (String[] child : children) if (child[1].equalsIgnoreCase(EXE) && !isFolder(child)) return id;
        if (depth == 0) return null;
        for (String[] child : children) {
            if (!isFolder(child)) continue;
            String found = findGame(resolver, tree, child[0], depth - 1);
            if (found != null) return found;
        }
        return null;
    }

    private static void list(ContentResolver resolver, Uri tree, String id, String prefix, List<Entry> out) {
        for (String[] child : children(resolver, tree, id)) {
            String path = prefix + child[1];
            if (isFolder(child)) list(resolver, tree, child[0], path + "/", out);
            else out.add(new Entry(path, child[0], Long.parseLong(child[3])));
        }
    }

    private static boolean isFolder(String[] child) { return DocumentsContract.Document.MIME_TYPE_DIR.equals(child[2]); }

    /** {id, name, MIME type, size} of each child of a folder. */
    private static List<String[]> children(ContentResolver resolver, Uri tree, String id) {
        List<String[]> out = new ArrayList<>();
        String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE};
        try (Cursor cursor = resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)) {
            while (cursor != null && cursor.moveToNext())
                out.add(new String[] {cursor.getString(0), cursor.getString(1), cursor.getString(2),
                        String.valueOf(cursor.isNull(3) ? 0 : cursor.getLong(3))});
        }
        return out;
    }

    // ---- From a ZIP ------------------------------------------------------------------------------------

    /** Copies the game from a ZIP of the game folder: one pass to find SPEED2.EXE and check it, one to copy. */
    static void fromZip(Context context, Uri zip, Language language, Progress progress) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        String prefix = null;
        long total = 0;
        List<String[]> sizes = new ArrayList<>();
        try (ZipInputStream input = new ZipInputStream(resolver.openInputStream(zip))) {
            for (ZipEntry entry; (entry = input.getNextEntry()) != null; ) {
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\', '/');
                String lower = name.toLowerCase(Locale.ROOT);
                if (prefix == null && (lower.equals(EXE) || lower.endsWith("/" + EXE))) {
                    prefix = name.substring(0, name.length() - EXE.length());
                    checkExe(context, input);
                }
                sizes.add(new String[] {name, String.valueOf(entry.getSize())});
            }
        }
        if (prefix == null) throw new Refused(context.getString(R.string.setup_no_exe));
        for (String[] entry : sizes)
            if (entry[0].startsWith(prefix) && wanted(entry[0].substring(prefix.length()), language))
                total += Math.max(0, Long.parseLong(entry[1]));
        File root = prepareRoot(context, total);
        long done = 0;
        try (ZipInputStream input = new ZipInputStream(resolver.openInputStream(zip))) {
            for (ZipEntry entry; (entry = input.getNextEntry()) != null; ) {
                String name = entry.getName().replace('\\', '/');
                if (entry.isDirectory() || !name.startsWith(prefix)) continue;
                String path = name.substring(prefix.length());
                if (path.contains("..") || !wanted(path, language)) continue;
                File target = new File(root, path);
                if (!(target.isFile() && target.length() == entry.getSize())) write(input, target);
                done += Math.max(0, entry.getSize());
                progress.update(done, total);
            }
        }
        finish(context, root);
    }

    // ---- Shared ----------------------------------------------------------------------------------------

    private static void checkExe(Context context, InputStream input) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            for (int read; (read = input.read(buffer)) > 0; ) digest.update(buffer, 0, read);
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b));
            if (!EXE_SHA256.equals(hex.toString())) throw new Refused(context.getString(R.string.setup_wrong_exe));
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IOException(impossible); }
    }

    private static File prepareRoot(Context context, long total) throws IOException {
        File root = root(context);
        if (!root.isDirectory() && !root.mkdirs()) throw new IOException("Cannot create " + root);
        new File(root, DONE).delete();
        long free = root.getUsableSpace();
        if (free < total)
            throw new Refused(context.getString(R.string.setup_no_space, gigabytes(total), gigabytes(free)));
        return root;
    }

    static String gigabytes(long bytes) { return String.format(Locale.getDefault(), "%.1f GB", bytes / 1e9); }

    private static void write(InputStream input, File target) throws IOException {
        File folder = target.getParentFile();
        if (folder != null && !folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot create " + folder);
        File part = new File(target.getPath() + ".part");
        try (OutputStream output = new FileOutputStream(part)) {
            byte[] buffer = new byte[1 << 16];
            for (int read; (read = input.read(buffer)) > 0; ) output.write(buffer, 0, read);
        }
        if (!part.renameTo(target)) throw new IOException("Cannot write " + target);
    }

    private static void finish(Context context, File root) throws IOException {
        StringBuilder missing = new StringBuilder();
        for (String folder : FOLDERS)
            if (!new File(root, folder).isDirectory()) missing.append(missing.length() == 0 ? "" : ", ").append(folder);
        if (missing.length() > 0) throw new Refused(context.getString(R.string.setup_missing_folders, missing));
        try (OutputStream output = new FileOutputStream(new File(root, DONE))) { output.write('1'); }
    }
}
