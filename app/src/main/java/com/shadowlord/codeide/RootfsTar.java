package com.shadowlord.codeide;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Minimal tar reader for Linux root filesystems (ustar, GNU long names, PAX paths). */
public final class RootfsTar {
    /** The file operations that need platform APIs. */
    public interface Fs {
        void symlink(String target, File link) throws IOException;
        void chmod(File file, int mode) throws IOException;
    }

    public static void extract(InputStream in, File root, Fs fs) throws IOException {
        String base = root.getCanonicalPath();
        byte[] h = new byte[512];
        byte[] buf = new byte[64 * 1024];
        String longName = null, longLink = null;
        while (readFully(in, h, 512)) {
            if (h[0] == 0) break; // end-of-archive block
            long size = number(h, 124, 12);
            char type = (char) h[156];

            if (type == 'L') { longName = cString(data(in, size)); continue; }
            if (type == 'K') { longLink = cString(data(in, size)); continue; }
            if (type == 'x') {
                String pax = new String(data(in, size), StandardCharsets.UTF_8);
                String p = paxValue(pax, "path"), l = paxValue(pax, "linkpath");
                if (p != null) longName = p;
                if (l != null) longLink = l;
                continue;
            }
            if (type == 'g') { data(in, size); continue; }

            String name = longName != null ? longName : text(h, 0, 100);
            if (longName == null && text(h, 257, 5).equals("ustar")) {
                String prefix = text(h, 345, 155);
                if (!prefix.isEmpty()) name = prefix + "/" + name;
            }
            String link = longLink != null ? longLink : text(h, 157, 100);
            longName = null;
            longLink = null;
            int mode = (int) number(h, 100, 8) & 0777;

            File out = safe(root, base, name);
            long left = size;
            if (out != null) {
                File parent = out.getParentFile();
                if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot create " + parent);
                if (type == '5') {
                    if (!out.isDirectory() && !out.mkdirs()) throw new IOException("Cannot create " + out);
                    fs.chmod(out, mode | 0700);
                } else if (type == '2') {
                    out.delete();
                    fs.symlink(link, out);
                } else if (type == '1') {
                    // Android forbids hard links in app storage, so copy the file.
                    File src = safe(root, base, link);
                    if (src != null && src.isFile()) {
                        out.delete();
                        try (InputStream s = new FileInputStream(src); OutputStream o = new FileOutputStream(out)) {
                            int n;
                            while ((n = s.read(buf)) > 0) o.write(buf, 0, n);
                        }
                        fs.chmod(out, mode | 0600);
                    }
                } else if (type == '0' || type == 0 || type == '7') {
                    out.delete();
                    try (OutputStream o = new FileOutputStream(out)) {
                        while (left > 0) {
                            int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                            if (n < 0) throw new EOFException("Truncated archive");
                            o.write(buf, 0, n);
                            left -= n;
                        }
                    }
                    fs.chmod(out, mode | 0600);
                }
                // Device nodes and FIFOs are skipped: /dev is bound from Android.
            }
            skip(in, left + (512 - size % 512) % 512);
        }
    }

    /** Returns null for the root itself or anything that would land outside it. */
    private static File safe(File root, String base, String name) throws IOException {
        StringBuilder clean = new StringBuilder();
        for (String part : name.split("/")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) return null;
            if (clean.length() > 0) clean.append('/');
            clean.append(part);
        }
        if (clean.length() == 0) return null;
        File f = new File(root, clean.toString());
        String parent = f.getParentFile().getCanonicalPath();
        if (!parent.equals(base) && !parent.startsWith(base + File.separator)) return null;
        return f;
    }

    private static boolean readFully(InputStream in, byte[] b, int len) throws IOException {
        int off = 0;
        while (off < len) {
            int n = in.read(b, off, len - off);
            if (n < 0) {
                if (off == 0) return false;
                throw new EOFException("Truncated archive");
            }
            off += n;
        }
        return true;
    }

    private static byte[] data(InputStream in, long size) throws IOException {
        if (size > 1 << 20) throw new IOException("Oversized tar header");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] block = new byte[512];
        for (long left = size; left > 0; left -= 512) {
            if (!readFully(in, block, 512)) throw new EOFException("Truncated archive");
            out.write(block, 0, (int) Math.min(512, left));
        }
        return out.toByteArray();
    }

    private static void skip(InputStream in, long n) throws IOException {
        byte[] b = new byte[4096];
        while (n > 0) {
            int r = in.read(b, 0, (int) Math.min(b.length, n));
            if (r < 0) throw new EOFException("Truncated archive");
            n -= r;
        }
    }

    private static String text(byte[] h, int off, int len) {
        int end = off;
        while (end < off + len && h[end] != 0) end++;
        return new String(h, off, end - off, StandardCharsets.UTF_8);
    }

    private static String cString(byte[] b) {
        return text(b, 0, b.length);
    }

    private static long number(byte[] h, int off, int len) {
        long v = 0;
        if ((h[off] & 0x80) != 0) { // GNU base-256
            v = h[off] & 0x7f;
            for (int i = off + 1; i < off + len; i++) v = (v << 8) | (h[i] & 0xff);
            return v;
        }
        for (int i = off; i < off + len; i++) {
            if (h[i] >= '0' && h[i] <= '7') v = v * 8 + (h[i] - '0');
            else if (v > 0 || h[i] == 0) break;
        }
        return v;
    }

    private static String paxValue(String pax, String key) {
        for (String line : pax.split("\n")) {
            int space = line.indexOf(' ');
            if (space > 0 && line.startsWith(key + "=", space + 1)) return line.substring(space + key.length() + 2);
        }
        return null;
    }
}
