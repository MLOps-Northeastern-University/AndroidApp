package com.careloop.patient.wear;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import com.careloop.patient.core.watch.AccelChunk;
import com.careloop.patient.core.watch.DataLayer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Chunks waiting for the phone, each sealed in a file of its own (files/queue/name.bin). Sender moves them to the
 * phone a few at a time; the phone's receipt deletes them. Nothing is kept longer than {@link #KEEP}: the phone
 * drops raw movement it cannot send after the same time.
 */
final class ChunkQueue {
    static final Duration KEEP = Duration.ofDays(3);
    private static final String DIR = "queue";
    private static final String EXT = ".bin";

    private ChunkQueue() {}

    /** Seals and stores one chunk. Nothing is stored once the phone has turned recording off or ended it. */
    static synchronized void add(Context ctx, AccelChunk c) throws IOException {
        if (!WatchPrefs.get(ctx).enabled()) return;
        byte[] sealed;
        try {
            sealed = Sealed.seal(c.encode());
        } catch (GeneralSecurityException e) {
            throw new IOException("seal", e);
        }
        AtomicFile f = new AtomicFile(new File(dir(ctx), DataLayer.chunkName(c.clientId()) + EXT));
        FileOutputStream os = f.startWrite();
        try {
            os.write(sealed);
            f.finishWrite(os);
        } catch (IOException e) {
            f.failWrite(os);
            throw e;
        }
    }

    /** Names, oldest first. */
    static synchronized List<String> names(Context ctx) {
        List<String> out = new ArrayList<>();
        File[] files = dir(ctx).listFiles();
        if (files == null) return out;
        for (File f : files) {
            String n = f.getName();
            if (n.endsWith(EXT)) out.add(n.substring(0, n.length() - EXT.length()));
        }
        out.sort(Comparator.comparingLong(DataLayer::startOf));
        return out;
    }

    /** The encoded chunk, or null when the file is gone or cannot be opened. */
    static byte[] read(Context ctx, String name) {
        File f = new File(dir(ctx), name + EXT);
        if (!f.exists()) return null;
        try (FileInputStream in = new AtomicFile(f).openRead()) {
            byte[] sealed = new byte[(int) f.length()];
            int off = 0, n;
            while (off < sealed.length && (n = in.read(sealed, off, sealed.length - off)) > 0) off += n;
            return Sealed.open(sealed);
        } catch (IOException | GeneralSecurityException e) {
            return null;
        }
    }

    static synchronized void delete(Context ctx, String name) {
        new AtomicFile(new File(dir(ctx), name + EXT)).delete();
    }

    /** At the end: every file, then the key. */
    static synchronized void clear(Context ctx) {
        File[] files = dir(ctx).listFiles();
        if (files != null) for (File f : files) if (!f.delete()) Log.w(MainActivity.TAG, "queue file not deleted");
        try {
            Sealed.destroy();
        } catch (GeneralSecurityException e) {
            Log.w(MainActivity.TAG, "queue key not destroyed: " + e.getClass().getSimpleName());
        }
    }

    private static File dir(Context ctx) {
        File d = new File(ctx.getApplicationContext().getFilesDir(), DIR);
        if (!d.exists() && !d.mkdirs()) Log.w(MainActivity.TAG, "queue folder not created");
        return d;
    }
}
