package org.dynmap.utils;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * DynmapReborn: lossless PNG encoder that makes smaller files than Java's built-in PNG writer.
 * The decoded image is exactly the same as the input (every pixel, including the colour values of
 * transparent pixels). It saves space by:
 *  - using a colour palette (1, 2, 4 or 8 bits per pixel) when the image has 256 colours or fewer,
 *    or plain RGB (no alpha channel) when no pixel is transparent;
 *  - no PNG row filtering: map tiles are made of repeated block textures, which compress best
 *    unfiltered (tested: other filters gained under 1% for several times the CPU time);
 *  - maximum zlib compression.
 */
public class PngEncoder {
    private static final byte[] SIGNATURE = { (byte)137, 80, 78, 71, 13, 10, 26, 10 };
    private static final int COLOR_RGB = 2, COLOR_PALETTE = 3, COLOR_RGBA = 6;

    /** Encode image as PNG. Returns null if the image can't be handled (caller should use ImageIO). */
    public static byte[] encode(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        if((w <= 0) || (h <= 0))
            return null;
        if(img.getColorModel().isAlphaPremultiplied())
            return null;
        int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
        try {
            return encode(argb, w, h, img.getColorModel().hasAlpha());
        } catch (IOException iox) {
            return null;
        }
    }

    /** Encode ARGB pixels (non-premultiplied) as PNG. hasalpha = false means alpha is ignored (always opaque). */
    public static byte[] encode(int[] argb, int w, int h, boolean hasalpha) throws IOException {
        int n = w * h;
        if(!hasalpha) {     /* No alpha channel in the source - all pixels opaque */
            int[] a = new int[n];
            for(int i = 0; i < n; i++) a[i] = argb[i] | 0xFF000000;
            argb = a;
        }
        /* Find distinct colours (up to 257), and whether any pixel is not fully opaque */
        boolean opaque = true;
        for(int i = 0; i < n; i++) {
            if((argb[i] >>> 24) != 0xFF) { opaque = false; break; }
        }
        int[] palette = findPalette(argb);

        /* Palette when it fits (true colour was tested to rarely be smaller then) */
        if(palette != null)
            return encodePalette(argb, w, h, palette);
        return encodeTrueColor(argb, w, h, opaque);
    }

    /* Returns sorted palette (non-opaque colours first, then by frequency) or null if more than 256 colours */
    private static int[] findPalette(int[] argb) {
        /* Small open-addressing hash table of colour -> count */
        int size = 1024;
        int[] keys = new int[size];
        int[] counts = new int[size];
        boolean[] used = new boolean[size];
        int distinct = 0;
        int last = 0; int lastslot = -1;
        for(int i = 0; i < argb.length; i++) {
            int c = argb[i];
            if((lastslot >= 0) && (c == last)) { counts[lastslot]++; continue; }
            int slot = (c * 0x9E3779B1) >>> 22;    /* 10 bits */
            while(used[slot] && (keys[slot] != c))
                slot = (slot + 1) & (size - 1);
            if(!used[slot]) {
                if(distinct == 256)
                    return null;
                used[slot] = true; keys[slot] = c; distinct++;
            }
            counts[slot]++;
            last = c; lastslot = slot;
        }
        long[] order = new long[distinct];  /* (sort key << 32) | colour */
        int k = 0;
        for(int s = 0; s < size; s++) {
            if(!used[s]) continue;
            int c = keys[s];
            long opaquekey = ((c >>> 24) == 0xFF) ? 1L : 0L;   /* Non-opaque first (keeps tRNS chunk short) */
            long freqkey = 0x7FFFFFFFL - counts[s];             /* Then most frequent first */
            order[k++] = (((opaquekey << 31) | freqkey) << 32) | (c & 0xFFFFFFFFL);
        }
        Arrays.sort(order);
        int[] pal = new int[distinct];
        for(int i = 0; i < distinct; i++)
            pal[i] = (int)order[i];
        return pal;
    }

    private static byte[] encodePalette(int[] argb, int w, int h, int[] palette) throws IOException {
        int np = palette.length;
        int bits = (np <= 2) ? 1 : ((np <= 4) ? 2 : ((np <= 16) ? 4 : 8));
        /* Colour -> index lookup */
        int size = 1024;
        int[] keys = new int[size]; int[] idx = new int[size]; boolean[] used = new boolean[size];
        for(int i = 0; i < np; i++) {
            int slot = (palette[i] * 0x9E3779B1) >>> 22;
            while(used[slot]) slot = (slot + 1) & (size - 1);
            used[slot] = true; keys[slot] = palette[i]; idx[slot] = i;
        }
        int rowbytes = (w * bits + 7) / 8;
        byte[] rows = new byte[rowbytes * h];
        int ppb = 8 / bits;
        for(int y = 0; y < h; y++) {
            int ro = y * rowbytes;
            for(int x = 0; x < w; x++) {
                int c = argb[y * w + x];
                int slot = (c * 0x9E3779B1) >>> 22;
                while(keys[slot] != c) slot = (slot + 1) & (size - 1);
                int v = idx[slot];
                if(bits == 8)
                    rows[ro + x] = (byte)v;
                else {
                    int shift = (ppb - 1 - (x % ppb)) * bits;
                    rows[ro + x / ppb] |= (byte)(v << shift);
                }
            }
        }
        byte[] plte = new byte[np * 3];
        int ntrns = 0;
        for(int i = 0; i < np; i++) {
            plte[i*3] = (byte)(palette[i] >> 16);
            plte[i*3+1] = (byte)(palette[i] >> 8);
            plte[i*3+2] = (byte)palette[i];
            if((palette[i] >>> 24) != 0xFF) ntrns = i + 1;
        }
        byte[] trns = null;
        if(ntrns > 0) {
            trns = new byte[ntrns];
            for(int i = 0; i < ntrns; i++) trns[i] = (byte)(palette[i] >>> 24);
        }
        byte[] idat = deflate(unfiltered(rows, h, rowbytes));
        return writePng(w, h, bits, COLOR_PALETTE, plte, trns, idat);
    }

    private static byte[] encodeTrueColor(int[] argb, int w, int h, boolean opaque) throws IOException {
        int bpp = opaque ? 3 : 4;
        int rowbytes = w * bpp;
        byte[] rows = new byte[rowbytes * h];
        int o = 0;
        for(int i = 0; i < argb.length; i++) {
            int c = argb[i];
            rows[o++] = (byte)(c >> 16);
            rows[o++] = (byte)(c >> 8);
            rows[o++] = (byte)c;
            if(!opaque) rows[o++] = (byte)(c >>> 24);
        }
        byte[] idat = deflate(unfiltered(rows, h, rowbytes));
        return writePng(w, h, 8, opaque ? COLOR_RGB : COLOR_RGBA, null, null, idat);
    }

    /* PNG scanlines with filter type 0 (none) in front of every row */
    private static byte[] unfiltered(byte[] rows, int h, int rowbytes) {
        byte[] out = new byte[(rowbytes + 1) * h];
        for(int y = 0; y < h; y++)
            System.arraycopy(rows, y * rowbytes, out, y * (rowbytes + 1) + 1, rowbytes);
        return out;
    }

    private static byte[] deflate(byte[] data) {
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            d.setInput(data);
            d.finish();
            ByteArrayOutputStream bos = new ByteArrayOutputStream(data.length / 2 + 64);
            byte[] buf = new byte[16384];
            while(!d.finished()) {
                int len = d.deflate(buf);
                bos.write(buf, 0, len);
            }
            return bos.toByteArray();
        } finally {
            d.end();
        }
    }

    private static byte[] writePng(int w, int h, int bits, int colortype, byte[] plte, byte[] trns, byte[] idat) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(idat.length + 1024);
        bos.write(SIGNATURE);
        byte[] ihdr = new byte[13];
        putInt(ihdr, 0, w); putInt(ihdr, 4, h);
        ihdr[8] = (byte)bits; ihdr[9] = (byte)colortype;
        ihdr[10] = 0; ihdr[11] = 0; ihdr[12] = 0;  /* deflate, adaptive filtering, no interlace */
        writeChunk(bos, "IHDR", ihdr);
        if(plte != null) writeChunk(bos, "PLTE", plte);
        if(trns != null) writeChunk(bos, "tRNS", trns);
        writeChunk(bos, "IDAT", idat);
        writeChunk(bos, "IEND", new byte[0]);
        return bos.toByteArray();
    }

    private static void writeChunk(ByteArrayOutputStream bos, String type, byte[] data) throws IOException {
        byte[] len = new byte[4];
        putInt(len, 0, data.length);
        bos.write(len);
        byte[] t = type.getBytes("US-ASCII");
        bos.write(t);
        bos.write(data);
        CRC32 crc = new CRC32();
        crc.update(t);
        crc.update(data);
        byte[] c = new byte[4];
        putInt(c, 0, (int)crc.getValue());
        bos.write(c);
    }

    private static void putInt(byte[] b, int o, int v) {
        b[o] = (byte)(v >>> 24); b[o+1] = (byte)(v >>> 16); b[o+2] = (byte)(v >>> 8); b[o+3] = (byte)v;
    }
}
