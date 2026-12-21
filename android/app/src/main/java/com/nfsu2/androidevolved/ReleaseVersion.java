package com.nfsu2.androidevolved;

/** Compare release tags numerically (0.10.0 > 0.5.4), never by text or publication date. Our builds add
 *  "-mali.N" to the original port's version they come from: 0.14.21-mali.2 > 0.14.21-mali.1 > 0.14.21. */
final class ReleaseVersion {
    private static int[] parse(String version) {
        if (version == null || !version.matches("v?[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}(-mali\\.[0-9]{1,9})?")) return null;
        String[] main = version.replaceFirst("^v", "").split("-mali\\.");
        String[] parts = main[0].split("\\.");
        return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
                main.length > 1 ? Integer.parseInt(main[1]) : 0};
    }
    static boolean newer(String remote, String installed) {
        int[] a = parse(remote), b = parse(installed);
        if (a == null || b == null) return false;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) return a[i] > b[i];
        return false;
    }
}
