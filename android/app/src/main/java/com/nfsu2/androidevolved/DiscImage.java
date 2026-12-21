package com.nfsu2.androidevolved;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The files of a disc image, read with random access in plain Java (no Android classes: pruebas/disco tests it on
 * a PC). File systems: ISO 9660 with its Joliet names, and UDF 1.02-2.60 (also the metadata partition of 2.50 and
 * later) for discs with no ISO 9660 tree. Images: 2048-byte sectors (.iso), raw CD sectors of 2352 or 2336 bytes
 * (.bin, .img, .mdf) and Nero's .nrg. Nothing is extracted here: {@link #open} streams one file.
 */
final class DiscImage {
    /** Why an image cannot be read. */
    enum Problem { NOT_A_DISC, CUT, DAMAGED, UDF_VIRTUAL }

    static final class Failure extends IOException {
        final Problem problem;
        final String detail;
        Failure(Problem problem, String detail) { super(problem + ": " + detail); this.problem = problem; this.detail = detail; }
    }

    /** A file of the disc. Its bytes are the ranges of the image in order; a range starting at -1 reads as zeros. */
    static final class Entry {
        final String path;
        final long size;
        final long[] starts, lengths;
        final byte[] inline;
        Entry(String path, long size, long[] starts, long[] lengths, byte[] inline) {
            this.path = path; this.size = size; this.starts = starts; this.lengths = lengths; this.inline = inline;
        }
    }

    private static final int SECTOR = 2048, MAX_DEPTH = 32, MAX_FILES = 200_000;
    /** {offset of sector 0 in the file, bytes per sector, offset of the data in a sector}. */
    private static final int[][] LAYOUTS = {{0, 2048, 0}, {0, 2352, 16}, {0, 2352, 24}, {0, 2336, 8}, {307200, 2048, 0}};

    private final FileChannel channel;
    private final long fileSize, base;
    private final int raw, header;
    private final List<Entry> files = new ArrayList<>();
    /** "ISO 9660", "Joliet" or "UDF 2.01", for the log. */
    final String format;

    DiscImage(FileChannel channel) throws IOException {
        this.channel = channel;
        fileSize = channel.size();
        int[] layout = findLayout();
        if (layout == null) throw new Failure(Problem.NOT_A_DISC, "no ISO 9660 or UDF volume descriptor");
        base = layout[0]; raw = layout[1]; header = layout[2];
        format = readTree();
    }

    List<Entry> files() { return files; }

    /** Logical sectors in the image. */
    long sectors() { return (fileSize - base) / raw; }

    // ---- Sectors -----------------------------------------------------------------------------------------

    private int[] findLayout() throws IOException {
        byte[] sector = new byte[8];
        for (int[] layout : LAYOUTS) {
            long position = layout[0] + 16L * layout[1] + layout[2];
            if (position + sector.length > fileSize) continue;
            readPhysical(position, sector, 0, sector.length);
            String id = new String(sector, 1, 5, StandardCharsets.US_ASCII);
            if (id.equals("CD001") || id.equals("BEA01") || id.startsWith("NSR0")) return layout;
        }
        return null;
    }

    private void readPhysical(long position, byte[] into, int offset, int length) throws IOException {
        ByteBuffer buffer = ByteBuffer.wrap(into, offset, length);
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer, position + buffer.position() - offset);
            if (read < 0) throw new Failure(Problem.CUT, "byte " + (position + buffer.position() - offset));
        }
    }

    /** Where a logical byte lies in the file. */
    private long physical(long logical) { return base + logical / SECTOR * raw + header + logical % SECTOR; }

    private void read(long logical, byte[] into, int offset, int length) throws IOException {
        if (raw == SECTOR) { readPhysical(base + logical, into, offset, length); return; }
        while (length > 0) {
            int part = (int) Math.min(length, SECTOR - logical % SECTOR);
            readPhysical(physical(logical), into, offset, part);
            logical += part; offset += part; length -= part;
        }
    }

    private byte[] sector(long number) throws IOException {
        byte[] data = new byte[SECTOR];
        read(number * SECTOR, data, 0, SECTOR);
        return data;
    }

    private void checkInside(String path, long start, long length) throws Failure {
        if (start >= 0 && length > 0 && physical(start + length - 1) >= fileSize) throw new Failure(Problem.CUT, path);
    }

    // ---- Choosing a tree ---------------------------------------------------------------------------------

    private String readTree() throws IOException {
        byte[] primary = null, joliet = null;
        boolean udf = false;
        for (long number = 16; number < 16 + 64 && physical(number * SECTOR + 7) < fileSize; number++) {
            byte[] descriptor = sector(number);
            String id = new String(descriptor, 1, 5, StandardCharsets.US_ASCII);
            if (id.startsWith("NSR0")) { udf = true; continue; }
            if (id.equals("TEA01")) break;
            if (!id.equals("CD001")) continue;
            int type = descriptor[0] & 0xFF;
            if (type == 1 && primary == null) primary = descriptor;
            if (type == 2 && descriptor[88] == '%' && descriptor[89] == '/'
                    && (descriptor[90] == '@' || descriptor[90] == 'C' || descriptor[90] == 'E')) joliet = descriptor;
        }
        if (joliet != null) { isoTree(joliet, true); return "ISO 9660 + Joliet"; }
        if (udf) return "UDF " + new Udf().read();
        if (primary != null) { isoTree(primary, false); return "ISO 9660"; }
        throw new Failure(Problem.NOT_A_DISC, "no readable volume");
    }

    // ---- ISO 9660 and Joliet -----------------------------------------------------------------------------

    private void isoTree(byte[] descriptor, boolean joliet) throws IOException {
        long extent = u32(descriptor, 156 + 2), length = u32(descriptor, 156 + 10);
        isoDirectory(extent, length, "", joliet, 0, new HashSet<>());
    }

    private void isoDirectory(long extent, long length, String prefix, boolean joliet, int depth, Set<Long> seen) throws IOException {
        if (depth > MAX_DEPTH || !seen.add(extent)) throw new Failure(Problem.DAMAGED, "directory loop at " + prefix);
        if (length > 64L << 20) throw new Failure(Problem.DAMAGED, "directory " + prefix + " of " + length + " bytes");
        checkInside(prefix.isEmpty() ? "/" : prefix, extent * SECTOR, length);
        byte[] data = new byte[(int) length];
        read(extent * SECTOR, data, 0, data.length);
        List<long[]> pending = new ArrayList<>();
        for (int at = 0; at < data.length; ) {
            int size = data[at] & 0xFF;
            // A record never crosses a sector: zeros fill the rest of it.
            if (size == 0) { at = (at / SECTOR + 1) * SECTOR; continue; }
            if (size < 34 || at + size > data.length) throw new Failure(Problem.DAMAGED, "directory record in " + prefix);
            int flags = data[at + 25] & 0xFF, nameLength = data[at + 32] & 0xFF;
            long start = (u32(data, at + 2) + (data[at + 1] & 0xFF)) * SECTOR, bytes = u32(data, at + 10);
            boolean special = nameLength == 1 && (data[at + 33] == 0 || data[at + 33] == 1);
            if (!special && (flags & 0x04) == 0) {
                if (data[at + 26] != 0 || data[at + 27] != 0) throw new Failure(Problem.DAMAGED, "interleaved file in " + prefix);
                String name = isoName(data, at + 33, nameLength, joliet);
                if ((flags & 0x02) != 0) {
                    isoDirectory(u32(data, at + 2) + (data[at + 1] & 0xFF), bytes, prefix + name + "/", joliet, depth + 1, seen);
                } else {
                    // A file over 4 GB comes in several records with the same name; all but the last are flagged 0x80.
                    pending.add(new long[] {start, bytes});
                    if ((flags & 0x80) == 0) { addFile(prefix + name, pending, null); pending = new ArrayList<>(); }
                }
            }
            at += size;
        }
    }

    private static String isoName(byte[] data, int at, int length, boolean joliet) {
        String name = joliet ? new String(data, at, length & ~1, StandardCharsets.UTF_16BE)
                : new String(data, at, length, StandardCharsets.ISO_8859_1);
        int version = name.indexOf(';');
        if (version >= 0) name = name.substring(0, version);
        if (name.endsWith(".")) name = name.substring(0, name.length() - 1);
        return name;
    }

    private void addFile(String path, List<long[]> ranges, byte[] inline) throws Failure {
        if (files.size() >= MAX_FILES) throw new Failure(Problem.DAMAGED, "more than " + MAX_FILES + " files");
        long[] starts = new long[ranges.size()], lengths = new long[ranges.size()];
        long size = inline != null ? inline.length : 0;
        for (int i = 0; i < ranges.size(); i++) {
            starts[i] = ranges.get(i)[0]; lengths[i] = ranges.get(i)[1];
            checkInside(path, starts[i], lengths[i]);
            size += lengths[i];
        }
        files.add(new Entry(path, size, starts, lengths, inline));
    }

    // ---- UDF ---------------------------------------------------------------------------------------------

    /** The UDF tree: partitions, then the file set, then every directory from the root. */
    private final class Udf {
        /** A partition map: a physical partition (its first sector) or the metadata partition (its ranges in the image). */
        private final List<Object> partitions = new ArrayList<>();

        String read() throws IOException {
            byte[] anchor = anchor();
            long sequence = u32(anchor, 20), count = Math.min(256, u32(anchor, 16) / SECTOR);
            long[] starts = new long[65536];
            boolean[] known = new boolean[65536];
            byte[] logical = null;
            for (long i = 0; i < count; i++) {
                byte[] descriptor = sector(sequence + i);
                int tag = tagAt(descriptor, 0);
                if (tag == 8) break;
                if (tag == 5) { int number = u16(descriptor, 22); starts[number] = u32(descriptor, 188); known[number] = true; }
                if (tag == 6 && logical == null) logical = descriptor;
            }
            if (logical == null) throw new Failure(Problem.DAMAGED, "UDF without a logical volume descriptor");
            if (u32(logical, 212) != SECTOR) throw new Failure(Problem.DAMAGED, "UDF block size " + u32(logical, 212));
            mapPartitions(logical, starts, known);
            // The domain identifier's suffix holds the UDF revision, 0x0102 to 0x0260.
            int revision = u16(logical, 216 + 24);
            byte[] fileSet = block(u16(logical, 248 + 8), u32(logical, 248 + 4));
            if (tagAt(fileSet, 0) != 256) throw new Failure(Problem.DAMAGED, "UDF file set descriptor");
            directory(u16(fileSet, 400 + 8), u32(fileSet, 400 + 4), "", 0, new HashSet<>());
            return String.format(java.util.Locale.ROOT, "%x.%02x", revision >> 8, revision & 0xFF);
        }

        private byte[] anchor() throws IOException {
            long last = sectors() - 1;
            for (long number : new long[] {256, last, last - 256}) {
                if (number < 0 || number > last) continue;
                byte[] candidate = sector(number);
                if (tagAt(candidate, 0) == 2) return candidate;
            }
            throw new Failure(Problem.DAMAGED, "UDF anchor not found (sector 256 or the end of the image)");
        }

        private void mapPartitions(byte[] logical, long[] starts, boolean[] known) throws IOException {
            int maps = (int) u32(logical, 268);
            for (int i = 0, at = 440; i < maps; i++) {
                if (at + 2 > logical.length) throw new Failure(Problem.DAMAGED, "UDF partition maps");
                int type = logical[at] & 0xFF, length = logical[at + 1] & 0xFF;
                if (type == 1) {
                    partitions.add(physicalStart(u16(logical, at + 4), starts, known));
                } else if (type == 2) {
                    String id = new String(logical, at + 5, 23, StandardCharsets.US_ASCII).trim();
                    int number = u16(logical, at + 38);
                    if (id.startsWith("*UDF Virtual")) throw new Failure(Problem.UDF_VIRTUAL, id);
                    if (id.startsWith("*UDF Sparable")) partitions.add(physicalStart(number, starts, known));
                    else if (id.startsWith("*UDF Metadata")) {
                        partitions.add(metadata(physicalStart(number, starts, known), u32(logical, at + 40), u32(logical, at + 44)));
                    } else throw new Failure(Problem.DAMAGED, "UDF partition map " + id);
                } else throw new Failure(Problem.DAMAGED, "UDF partition map type " + type);
                at += Math.max(length, 6);
            }
            if (partitions.isEmpty()) throw new Failure(Problem.DAMAGED, "UDF without partitions");
        }

        private Long physicalStart(int number, long[] starts, boolean[] known) throws Failure {
            if (!known[number]) throw new Failure(Problem.DAMAGED, "UDF partition " + number + " has no descriptor");
            return starts[number];
        }

        /** The metadata file (or its mirror) lists where the metadata partition's blocks lie. */
        private List<long[]> metadata(long physical, long file, long mirror) throws IOException {
            partitions.add(physical);  // a temporary map, so the metadata file's own extents resolve
            int self = partitions.size() - 1;
            try {
                return fileEntry(self, file, "(metadata)").ranges;
            } catch (Failure damaged) {
                return fileEntry(self, mirror, "(metadata mirror)").ranges;
            } finally { partitions.remove(self); }
        }

        /** The image ranges of a run of blocks of a partition. */
        private void ranges(int partition, long block, long length, List<long[]> out) throws Failure {
            Object map = partition < partitions.size() ? partitions.get(partition) : null;
            if (map instanceof Long) { out.add(new long[] {((Long) map + block) * SECTOR, length}); return; }
            if (map == null) throw new Failure(Problem.DAMAGED, "UDF partition reference " + partition);
            @SuppressWarnings("unchecked") List<long[]> metadata = (List<long[]>) map;
            long offset = block * SECTOR;
            for (long[] range : metadata) {
                if (length <= 0) return;
                if (offset >= range[1]) { offset -= range[1]; continue; }
                long part = Math.min(length, range[1] - offset);
                out.add(new long[] {range[0] < 0 ? -1 : range[0] + offset, part});
                length -= part; offset = 0;
            }
            if (length > 0) throw new Failure(Problem.DAMAGED, "UDF block past the metadata partition");
        }

        private byte[] block(int partition, long number) throws IOException {
            List<long[]> where = new ArrayList<>();
            ranges(partition, number, SECTOR, where);
            byte[] data = new byte[SECTOR];
            int at = 0;
            for (long[] range : where) {
                if (range[0] >= 0) DiscImage.this.read(range[0], data, at, (int) range[1]);
                at += (int) range[1];
            }
            return data;
        }

        private final class Contents {
            final boolean directory;
            final List<long[]> ranges = new ArrayList<>();
            byte[] inline;
            Contents(boolean directory) { this.directory = directory; }
        }

        /** A file entry (tag 261) or extended file entry (266): what it is and where its bytes are. */
        private Contents fileEntry(int partition, long number, String path) throws IOException {
            byte[] entry = block(partition, number);
            int tag = tagAt(entry, 0);
            if (tag != 261 && tag != 266) throw new Failure(Problem.DAMAGED, "UDF file entry of " + path + " (tag " + tag + ")");
            int fileType = entry[16 + 11] & 0xFF, adType = u16(entry, 16 + 18) & 7;
            long size = u64(entry, 56);
            int extended = (int) u32(entry, tag == 261 ? 168 : 208), descriptors = (int) u32(entry, tag == 261 ? 172 : 212);
            int start = (tag == 261 ? 176 : 216) + extended;
            if (start + descriptors > entry.length || size < 0) throw new Failure(Problem.DAMAGED, "UDF file entry of " + path);
            Contents contents = new Contents(fileType == 4);
            if (adType == 3) {
                if (size > descriptors) throw new Failure(Problem.DAMAGED, "UDF embedded data of " + path);
                contents.inline = java.util.Arrays.copyOfRange(entry, start, start + (int) size);
                return contents;
            }
            long left = size;
            int continuations = 0;
            byte[] list = entry;
            int at = start, end = start + descriptors;
            while (left > 0) {
                int step = adType == 0 ? 8 : adType == 1 ? 16 : 20;
                if (adType > 2) throw new Failure(Problem.DAMAGED, "UDF allocation type " + adType + " in " + path);
                if (at + step > end) throw new Failure(Problem.DAMAGED, "UDF extents of " + path + " end early");
                long word = u32(list, at), length = word & 0x3FFFFFFFL;
                int kind = (int) (word >>> 30);
                long block = adType == 0 ? u32(list, at + 4) : u32(list, at + (adType == 1 ? 4 : 12));
                int part = adType == 0 ? partition : u16(list, at + (adType == 1 ? 8 : 16));
                at += step;
                if (length == 0) break;
                if (kind == 3) {
                    // The list goes on in an allocation extent descriptor (tag 258).
                    if (++continuations > 1000) throw new Failure(Problem.DAMAGED, "UDF extent loop in " + path);
                    list = block(part, block);
                    if (tagAt(list, 0) != 258) throw new Failure(Problem.DAMAGED, "UDF extent list of " + path);
                    at = 24; end = 24 + (int) Math.min(u32(list, 20), SECTOR - 24);
                    continue;
                }
                long used = Math.min(length, left);
                if (kind == 0) ranges(part, block, used, contents.ranges);
                else contents.ranges.add(new long[] {-1, used});  // allocated or not, unrecorded reads as zeros
                left -= used;
            }
            if (left > 0) throw new Failure(Problem.DAMAGED, "UDF extents of " + path + " are " + left + " bytes short");
            return contents;
        }

        private void directory(int partition, long number, String prefix, int depth, Set<String> seen) throws IOException {
            if (depth > MAX_DEPTH || !seen.add(partition + ":" + number)) throw new Failure(Problem.DAMAGED, "directory loop at " + prefix);
            Contents contents = fileEntry(partition, number, prefix.isEmpty() ? "/" : prefix);
            byte[] data = bytes(contents, prefix);
            for (int at = 0; at + 38 <= data.length; ) {
                if (tagAt(data, at) != 257) throw new Failure(Problem.DAMAGED, "UDF directory " + prefix);
                int characteristics = data[at + 18] & 0xFF, nameLength = data[at + 19] & 0xFF, use = u16(data, at + 36);
                int length = (38 + use + nameLength + 3) & ~3;
                if (at + 38 + use + nameLength > data.length) throw new Failure(Problem.DAMAGED, "UDF directory " + prefix);
                // Deleted (4) and parent (8) entries are not files.
                if ((characteristics & 0x0C) == 0 && nameLength > 0) {
                    String name = udfName(data, at + 38 + use, nameLength);
                    int childPartition = u16(data, at + 20 + 8);
                    long child = u32(data, at + 20 + 4);
                    if ((characteristics & 0x02) != 0) directory(childPartition, child, prefix + name + "/", depth + 1, seen);
                    else {
                        Contents file = fileEntry(childPartition, child, prefix + name);
                        if (!file.directory) addFile(prefix + name, file.ranges, file.inline);
                    }
                }
                at += length;
            }
        }

        private byte[] bytes(Contents contents, String path) throws IOException {
            if (contents.inline != null) return contents.inline;
            long total = 0;
            for (long[] range : contents.ranges) total += range[1];
            if (total > 64L << 20) throw new Failure(Problem.DAMAGED, "directory " + path + " of " + total + " bytes");
            byte[] data = new byte[(int) total];
            int at = 0;
            for (long[] range : contents.ranges) {
                checkInside(path, range[0], range[1]);
                if (range[0] >= 0) DiscImage.this.read(range[0], data, at, (int) range[1]);
                at += (int) range[1];
            }
            return data;
        }

        /** OSTA compressed unicode: 8 = one byte a character, 16 = UTF-16BE. */
        private String udfName(byte[] data, int at, int length) throws Failure {
            int compression = data[at] & 0xFF;
            if (compression == 8) return new String(data, at + 1, length - 1, StandardCharsets.ISO_8859_1);
            if (compression == 16) return new String(data, at + 1, (length - 1) & ~1, StandardCharsets.UTF_16BE);
            throw new Failure(Problem.DAMAGED, "UDF name encoding " + compression);
        }

        /** The identifier of the descriptor tag at a place, or -1 when its checksum is wrong. */
        private int tagAt(byte[] data, int at) {
            int sum = 0;
            for (int i = 0; i < 16; i++) if (i != 4) sum += data[at + i] & 0xFF;
            return (sum & 0xFF) == (data[at + 4] & 0xFF) ? u16(data, at) : -1;
        }
    }

    // ---- Reading a file ----------------------------------------------------------------------------------

    /** The first bytes of a file (to tell what an unknown file is). */
    byte[] head(Entry entry, int count) throws IOException {
        byte[] data = new byte[(int) Math.min(count, entry.size)];
        try (InputStream input = open(entry)) {
            int at = 0;
            for (int read; at < data.length && (read = input.read(data, at, data.length - at)) > 0; ) at += read;
        }
        return data;
    }

    InputStream open(Entry entry) {
        if (entry.inline != null) return new ByteArrayInputStream(entry.inline);
        return new InputStream() {
            int range;
            long within;

            @Override public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
            }

            @Override public int read(byte[] into, int offset, int length) throws IOException {
                while (range < entry.starts.length && within >= entry.lengths[range]) { range++; within = 0; }
                if (range >= entry.starts.length) return -1;
                int part = (int) Math.min(length, entry.lengths[range] - within);
                if (entry.starts[range] < 0) java.util.Arrays.fill(into, offset, offset + part, (byte) 0);
                else DiscImage.this.read(entry.starts[range] + within, into, offset, part);
                within += part;
                return part;
            }
        };
    }

    // ---- Little-endian fields ----------------------------------------------------------------------------

    private static int u16(byte[] data, int at) { return (data[at] & 0xFF) | (data[at + 1] & 0xFF) << 8; }
    private static long u32(byte[] data, int at) { return (u16(data, at) | (long) u16(data, at + 2) << 16) & 0xFFFFFFFFL; }
    private static long u64(byte[] data, int at) { return u32(data, at) | u32(data, at + 4) << 32; }
}
