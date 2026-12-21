package com.nfsu2.androidevolved;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the player picked, told from its first bytes, and what a disc or archive without SPEED2.EXE holds instead:
 * usually the game's installer. Plain Java, tested on a PC with pruebas/disco.
 */
final class CopyFormats {
    private CopyFormats() {}

    /** A picked file. UNKNOWN may still be a disc image (its marks are at 32 KB, not at the start). */
    enum Kind { ZIP, RAR, SEVEN_ZIP, GZIP, MS_CAB, INSTALLSHIELD, INNO, MSI, PROGRAM, DISC_DESCRIPTOR, UNKNOWN }

    static Kind sniff(byte[] head, String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (starts(head, 'P', 'K', 3, 4) || starts(head, 'P', 'K', 5, 6) || starts(head, 'P', 'K', 7, 8)) return Kind.ZIP;
        if (starts(head, 'R', 'a', 'r', '!')) return Kind.RAR;
        if (starts(head, '7', 'z', 0xBC, 0xAF)) return Kind.SEVEN_ZIP;
        if (starts(head, 0x1F, 0x8B)) return Kind.GZIP;
        if (starts(head, 'M', 'S', 'C', 'F')) return Kind.MS_CAB;
        if (starts(head, 'I', 'S', 'c', '(')) return Kind.INSTALLSHIELD;
        if (inno(head)) return Kind.INNO;
        if (starts(head, 0xD0, 0xCF, 0x11, 0xE0)) return Kind.MSI;
        if (starts(head, 'M', 'Z')) return Kind.PROGRAM;
        if (lower.endsWith(".cue") || lower.endsWith(".mds") || lower.endsWith(".ccd") || lower.endsWith(".toc")) return Kind.DISC_DESCRIPTOR;
        return Kind.UNKNOWN;
    }

    private static boolean starts(byte[] head, int... marks) {
        if (head.length < marks.length) return false;
        for (int i = 0; i < marks.length; i++) if ((head[i] & 0xFF) != marks[i]) return false;
        return true;
    }

    /** The data files of an Inno Setup installer (setup-1.bin…) begin with "idska32" (or "idska16"). */
    private static boolean inno(byte[] head) { return starts(head, 'i', 'd', 's', 'k', 'a'); }

    /** "50 4B 03 04 …", for a message about a format the app does not know. */
    static String hex(byte[] head, int count) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < Math.min(count, head.length); i++) text.append(String.format(Locale.ROOT, "%02X ", head[i] & 0xFF));
        return text.toString().trim();
    }

    /** A disc image inside a ZIP, by its name and size (unknown: -1); the game's own .bin files are small. */
    static boolean image(String path, long size) {
        String lower = path.toLowerCase(Locale.ROOT);
        boolean named = lower.endsWith(".iso") || lower.endsWith(".bin") || lower.endsWith(".mdf") || lower.endsWith(".nrg")
                || lower.endsWith(".img");
        return named && (size < 0 || size > 100_000_000L);
    }

    /** The folder that holds SPEED2.EXE ("" for the top, else ending in /), the shallowest one, or null. */
    static String gameFolder(List<String> paths) {
        String best = null;
        for (String path : paths) {
            String lower = path.toLowerCase(Locale.ROOT);
            if (!(lower.equals("speed2.exe") || lower.endsWith("/speed2.exe"))) continue;
            String folder = path.substring(0, path.length() - "speed2.exe".length());
            if (best == null || depth(folder) < depth(best)) best = folder;
        }
        return best;
    }

    private static int depth(String folder) { return folder.length() - folder.replace("/", "").length(); }

    // ---- Installers ----------------------------------------------------------------------------------------

    /** The kinds of installer a game disc of 2004 may hold, the most telling first. */
    enum Installer { INSTALLSHIELD, INNO, MS_CAB, MSI, SETUP }

    static final class Found {
        final Installer kind;
        final List<String> files;
        Found(Installer kind, List<String> files) { this.kind = kind; this.files = files; }
    }

    interface Heads { byte[] head(String path) throws IOException; }

    /** Files whose first bytes tell an installer: cabinets, InstallShield headers, .msi and Inno Setup's setup-N.bin. */
    static boolean telling(String path) {
        String lower = path.toLowerCase(Locale.ROOT), name = lower.substring(lower.lastIndexOf('/') + 1);
        return name.endsWith(".cab") || name.endsWith(".hdr") || name.endsWith(".msi") || name.startsWith("setup") && name.endsWith(".bin");
    }

    /** The installer among these files (paths of a disc, archive or folder), or null. Reads at most 64 heads. */
    static Found installer(List<String> paths, Heads heads) throws IOException {
        List<List<String>> found = new ArrayList<>();
        for (int i = 0; i < Installer.values().length; i++) found.add(new ArrayList<>());
        int read = 0;
        for (String path : paths) {
            String lower = path.toLowerCase(Locale.ROOT), name = lower.substring(lower.lastIndexOf('/') + 1);
            Installer kind = null;
            if (telling(name) && read++ < 64) {
                byte[] head = heads.head(path);
                if (starts(head, 'I', 'S', 'c', '(')) kind = Installer.INSTALLSHIELD;
                else if (inno(head)) kind = Installer.INNO;
                else if (starts(head, 'M', 'S', 'C', 'F')) kind = Installer.MS_CAB;
                else if (starts(head, 0xD0, 0xCF, 0x11, 0xE0)) kind = Installer.MSI;
            } else if (name.equals("setup.exe") || name.equals("autorun.inf") || name.equals("install.exe") || name.equals("autorun.exe")) {
                kind = Installer.SETUP;
            }
            if (kind != null) found.get(kind.ordinal()).add(path);
        }
        for (Installer kind : Installer.values()) {
            List<String> files = found.get(kind.ordinal());
            if (!files.isEmpty()) return new Found(kind, files.size() > 6 ? new ArrayList<>(files.subList(0, 6)) : files);
        }
        return null;
    }

    /** The console a disc is for ("PlayStation 2", "Xbox"…) by its files at the top, or null for a PC disc. */
    static String console(List<String> paths) {
        for (String path : paths) {
            String lower = path.toLowerCase(Locale.ROOT);
            if (lower.equals("system.cnf")) return "PlayStation 2";
            if (lower.equals("default.xbe")) return "Xbox";
            if (lower.equals("default.xex")) return "Xbox 360";
            if (lower.equals("ps3_game/param.sfo")) return "PlayStation 3";
        }
        return null;
    }

    /** The names at the top of a tree, for a message about what a disc holds instead of the game. */
    static String top(List<String> paths) {
        List<String> names = new ArrayList<>();
        for (String path : paths) {
            int slash = path.indexOf('/');
            String name = slash < 0 ? path : path.substring(0, slash + 1);
            if (!names.contains(name)) names.add(name);
            if (names.size() >= 12) { names.add("…"); break; }
        }
        return names.isEmpty() ? "—" : String.join(", ", names);
    }
}
