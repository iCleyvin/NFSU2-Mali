package com.nfsu2.androidevolved;

import java.io.File;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reads the images of make_images.py and compares every file with the folder they were made from. */
public final class DiscImageCheck {
    private static int failures;

    public static int run(String folder) throws Exception {
        Map<String, String> expected = new HashMap<>();
        for (String line : Files.readAllLines(new File(folder, "esperado.txt").toPath())) {
            String[] parts = line.split(" ");
            expected.put(parts[0].toUpperCase(Locale.ROOT), parts[1] + " " + parts[2]);
        }
        same("plano.iso", folder, expected, "", "ISO 9660", false);
        same("joliet.iso", folder, expected, "Need for Speed Underground 2/", "ISO 9660 + Joliet", true);
        same("udf.iso", folder, expected, "NFSU2/", "UDF", true);
        same("crudo.bin", folder, expected, "Need for Speed Underground 2/", "ISO 9660 + Joliet", true);
        same("nero.nrg", folder, expected, "Need for Speed Underground 2/", "ISO 9660 + Joliet", true);
        refused("cortado.iso", folder, DiscImage.Problem.CUT);
        refused("nodisco.iso", folder, DiscImage.Problem.NOT_A_DISC);
        installer(folder);
        sniffing();
        System.out.println(failures == 0 ? "TODO BIEN" : failures + " FALLOS");
        return failures == 0 ? 0 : 1;
    }

    private static void same(String name, String folder, Map<String, String> expected, String top, String format, boolean longNames) throws Exception {
        try (FileChannel channel = FileChannel.open(new File(folder, name).toPath(), StandardOpenOption.READ)) {
            DiscImage disc = new DiscImage(channel);
            check(name + ": formato " + disc.format, disc.format.startsWith(format));
            List<String> paths = new ArrayList<>();
            for (DiscImage.Entry entry : disc.files()) paths.add(entry.path);
            String game = CopyFormats.gameFolder(paths);
            check(name + ": carpeta del juego «" + game + "»", top.equalsIgnoreCase(game));
            int compared = 0;
            for (DiscImage.Entry entry : disc.files()) {
                String path = entry.path.substring(game.length());
                String want = expected.get(path.toUpperCase(Locale.ROOT));
                if (want == null) { check(name + ": archivo inesperado " + entry.path, false); continue; }
                check(name + ": " + path, want.equals(entry.size + " " + sha256(disc.open(entry))));
                compared++;
            }
            int wanted = longNames ? expected.size() : expected.size() - 1;
            check(name + ": " + compared + " de " + wanted + " archivos idénticos", compared == wanted);
            check(name + ": sin instalador", CopyFormats.installer(paths, path -> new byte[4]) == null);
        }
    }

    private static void refused(String name, String folder, DiscImage.Problem problem) throws Exception {
        try (FileChannel channel = FileChannel.open(new File(folder, name).toPath(), StandardOpenOption.READ)) {
            new DiscImage(channel);
            check(name + ": debía rechazarse con " + problem, false);
        } catch (DiscImage.Failure failure) {
            check(name + ": rechazada con " + failure.problem + " (" + failure.detail + ")", failure.problem == problem);
        }
    }

    private static void installer(String folder) throws Exception {
        installer(folder, "instalador.iso", CopyFormats.Installer.INSTALLSHIELD, "SETUP.EXE");
        installer(folder, "inno.iso", CopyFormats.Installer.INNO, "setup.exe");
    }

    private static void installer(String folder, String name, CopyFormats.Installer kind, String top) throws Exception {
        try (FileChannel channel = FileChannel.open(new File(folder, name).toPath(), StandardOpenOption.READ)) {
            DiscImage disc = new DiscImage(channel);
            List<String> paths = new ArrayList<>();
            Map<String, DiscImage.Entry> byPath = new HashMap<>();
            for (DiscImage.Entry entry : disc.files()) { paths.add(entry.path); byPath.put(entry.path, entry); }
            check(name + ": sin SPEED2.EXE", CopyFormats.gameFolder(paths) == null);
            CopyFormats.Found found = CopyFormats.installer(paths, path -> disc.head(byPath.get(path), 8));
            check(name + ": " + (found == null ? "nada" : found.kind + " " + found.files),
                    found != null && found.kind == kind && found.files.size() == 2);
            check(name + ": arriba " + CopyFormats.top(paths), CopyFormats.top(paths).contains(top));
        }
    }

    private static void sniffing() {
        check("sniff zip", CopyFormats.sniff(new byte[] {'P', 'K', 3, 4}, "a.zip") == CopyFormats.Kind.ZIP);
        check("sniff rar", CopyFormats.sniff("Rar!\u001a".getBytes(), "a.rar") == CopyFormats.Kind.RAR);
        check("sniff 7z", CopyFormats.sniff(new byte[] {'7', 'z', (byte) 0xBC, (byte) 0xAF, 0x27, 0x1C}, "a.7z") == CopyFormats.Kind.SEVEN_ZIP);
        check("sniff exe", CopyFormats.sniff("MZ\u0090".getBytes(), "setup.exe") == CopyFormats.Kind.PROGRAM);
        check("sniff cue", CopyFormats.sniff("FILE \"a.bin\"".getBytes(), "juego.cue") == CopyFormats.Kind.DISC_DESCRIPTOR);
        check("sniff inno", CopyFormats.sniff("idska32\u001a".getBytes(), "setup-1.bin") == CopyFormats.Kind.INNO);
        check("sniff iso", CopyFormats.sniff(new byte[64], "juego.iso") == CopyFormats.Kind.UNKNOWN);
        check("consola", "PlayStation 2".equals(CopyFormats.console(java.util.Arrays.asList("SYSTEM.CNF", "SLES_527.25")))
                && CopyFormats.console(java.util.Arrays.asList("setup.exe")) == null);
        check("imagen en zip", CopyFormats.image("x/NFSU2.iso", 700_000_000L) && !CopyFormats.image("LANGUAGES/English.bin", 40_000));
    }

    private static String sha256(InputStream input) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[7777];  // an odd size, so reads cross sector and extent edges
        try (InputStream in = input) { for (int n; (n = in.read(buffer)) > 0; ) digest.update(buffer, 0, n); }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b));
        return hex.toString();
    }

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "ok    " : "FALLO ") + what);
        if (!ok) failures++;
    }
}
