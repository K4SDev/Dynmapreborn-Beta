package org.dynmap;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import javax.imageio.ImageIO;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.dynmap.utils.FileLockManager;
import org.dynmap.utils.PngEncoder;

/**
 * DynmapReborn: '/dynmap optimizetiles' - re-compress existing PNG tiles with the smaller lossless encoder.
 * Nothing is re-rendered: each tile is read, encoded again, and only replaced if the new file is smaller
 * and decodes to exactly the same pixels. The file's date is kept, so Dynmap sees it as unchanged.
 * Runs on a few low-priority background threads; each tile is locked while it is being replaced.
 */
public class TileOptimizer {
    private static TileOptimizer active;

    private final File root;
    private final CommandSender sender;
    private final int nthreads;
    private volatile boolean stop;
    private final BlockingQueue<File> queue = new ArrayBlockingQueue<File>(1000);
    private static final File END = new File("");
    private final AtomicLong scanned = new AtomicLong(), optimized = new AtomicLong(), skipped = new AtomicLong(),
        failed = new AtomicLong(), bytesbefore = new AtomicLong(), bytesafter = new AtomicLong();
    private long starttime;

    private TileOptimizer(File root, CommandSender sender, int nthreads) {
        this.root = root;
        this.sender = sender;
        this.nthreads = nthreads;
    }

    /* '/dynmap optimizetiles [threads|stop]' */
    public static synchronized void command(CommandSender sender, String[] args, File tilesdir) {
        if((args.length > 1) && args[1].equalsIgnoreCase("stop")) {
            if(active == null)
                sender.sendMessage("No tile optimization is running.");
            else {
                active.stop = true;
                sender.sendMessage("Stopping tile optimization...");
            }
            return;
        }
        if(active != null) {
            sender.sendMessage("Tile optimization is already running - use '/dynmap optimizetiles stop' to stop it.");
            return;
        }
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
        if(args.length > 1) {
            try {
                threads = Math.max(1, Math.min(16, Integer.parseInt(args[1])));
            } catch (NumberFormatException nfx) {
                sender.sendMessage("Usage: /dynmap optimizetiles [threads|stop]");
                return;
            }
        }
        active = new TileOptimizer(tilesdir, sender, threads);
        active.start();
    }

    /* Stop any running optimization (plugin disable) */
    public static synchronized void stopAll() {
        if(active != null)
            active.stop = true;
    }

    private void start() {
        starttime = System.currentTimeMillis();
        message("Tile optimization started (" + nthreads + " threads) - tiles keep the same pixels, files get smaller.");
        final Thread[] workers = new Thread[nthreads];
        for(int i = 0; i < nthreads; i++) {
            workers[i] = new Thread(new Runnable() {
                public void run() { work(); }
            }, "Dynmap Tile Optimizer " + (i + 1));
            workers[i].setPriority(Thread.MIN_PRIORITY);
            workers[i].setDaemon(true);
            workers[i].start();
        }
        Thread walker = new Thread(new Runnable() {
            public void run() {
                walk();
                for(Thread t : workers) {
                    try { t.join(); } catch (InterruptedException ix) {}
                }
                finish();
            }
        }, "Dynmap Tile Optimizer");
        walker.setPriority(Thread.MIN_PRIORITY);
        walker.setDaemon(true);
        walker.start();
    }

    /* Walk tile folders, queueing PNG files */
    private void walk() {
        ArrayDeque<File> dirs = new ArrayDeque<File>();
        dirs.add(root);
        try {
            while((!stop) && (!dirs.isEmpty())) {
                File d = dirs.poll();
                String[] names = d.list();
                if(names == null) continue;
                Arrays.sort(names);
                for(String n : names) {
                    if(stop) break;
                    File f = new File(d, n);
                    if(f.isDirectory())
                        dirs.add(f);
                    else if(n.toLowerCase().endsWith(".png"))
                        queue.put(f);
                }
            }
            for(int i = 0; i < nthreads; i++)
                queue.put(END);
        } catch (InterruptedException ix) {
            stop = true;
        }
    }

    private void work() {
        while(true) {
            File f;
            try {
                f = queue.poll(1, TimeUnit.SECONDS);
            } catch (InterruptedException ix) {
                return;
            }
            if(f == END) return;
            if(f == null) {
                if(stop) return;
                continue;
            }
            if(stop) continue;      /* Drain queue */
            optimize(f);
            long n = scanned.incrementAndGet();
            if((n % 10000) == 0)
                progress();
        }
    }

    private void optimize(File f) {
        FileLockManager.getWriteLock(f);
        try {
            if(!f.isFile()) return;
            long oldtime = f.lastModified();
            byte[] old = Files.readAllBytes(f.toPath());
            if(isMaxCompressed(old)) {  /* Already at maximum compression (optimized before) - nothing to gain */
                skipped.incrementAndGet();
                bytesbefore.addAndGet(old.length);
                bytesafter.addAndGet(old.length);
                return;
            }
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(old));
            if(img == null) { failed.incrementAndGet(); return; }
            int w = img.getWidth(), h = img.getHeight();
            int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
            byte[] nb = PngEncoder.encode(argb, w, h, true);
            if((nb == null) || (nb.length >= old.length)) {   /* Not smaller - leave as is */
                skipped.incrementAndGet();
                bytesbefore.addAndGet(old.length);
                bytesafter.addAndGet(old.length);
                return;
            }
            /* Check new file decodes to exactly the same pixels */
            BufferedImage check = ImageIO.read(new ByteArrayInputStream(nb));
            if((check == null) || (check.getWidth() != w) || (check.getHeight() != h) ||
                (!Arrays.equals(argb, check.getRGB(0, 0, w, h, null, 0, w)))) {
                failed.incrementAndGet();
                Log.warning("Tile optimization: re-encoded " + f.getPath() + " did not match - left unchanged");
                return;
            }
            /* Write to temporary file, then replace the original */
            File tmp = new File(f.getPath() + ".tmp");
            Files.write(tmp.toPath(), nb);
            tmp.setLastModified(oldtime);
            try {
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException iox) {
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            f.setLastModified(oldtime);
            optimized.incrementAndGet();
            bytesbefore.addAndGet(old.length);
            bytesafter.addAndGet(nb.length);
        } catch (Exception x) {
            failed.incrementAndGet();
            Log.warning("Tile optimization: error on " + f.getPath() + " - " + x);
        } finally {
            FileLockManager.releaseWriteLock(f);
        }
    }

    /* True if the PNG's image data uses maximum zlib compression (header 78 DA): written by our encoder
     * (or another optimizer) - Java's own PNG writer uses a lower level (78 5E). Skipping it costs nothing. */
    private static boolean isMaxCompressed(byte[] png) {
        int i = 8;
        while(i + 12 <= png.length) {
            int len = ((png[i] & 0xFF) << 24) | ((png[i+1] & 0xFF) << 16) | ((png[i+2] & 0xFF) << 8) | (png[i+3] & 0xFF);
            if((png[i+4] == 'I') && (png[i+5] == 'D') && (png[i+6] == 'A') && (png[i+7] == 'T'))
                return (len >= 2) && (i + 10 <= png.length) && ((png[i+8] & 0xFF) == 0x78) && ((png[i+9] & 0xFF) == 0xDA);
            if((len < 0) || (len > png.length))
                return false;
            i += 12 + len;
        }
        return false;
    }

    private String summary() {
        long before = bytesbefore.get(), after = bytesafter.get();
        double pct = (before > 0) ? (100.0 * (before - after) / before) : 0.0;
        return String.format("%d tiles checked, %d made smaller, %d already small, %d errors - %.1f MB -> %.1f MB (%.1f%% saved)",
            scanned.get(), optimized.get(), skipped.get(), failed.get(), before / 1048576.0, after / 1048576.0, pct);
    }

    private void progress() {
        message("Tile optimization in progress - " + summary());
    }

    private void finish() {
        long secs = (System.currentTimeMillis() - starttime) / 1000;
        message("Tile optimization " + (stop ? "stopped" : "finished") + " after " + secs + "s - " + summary());
        synchronized(TileOptimizer.class) {
            if(active == this)
                active = null;
        }
    }

    private void message(String msg) {
        Log.info(msg);
        if((sender instanceof Player) && ((Player)sender).isOnline())
            sender.sendMessage(msg);
    }
}
