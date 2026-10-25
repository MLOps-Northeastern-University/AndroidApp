package com.careloop.patient.core.watch;

/**
 * The Wearable Data Layer names the phone app and the watch app (:wear) share. The phone writes one config item;
 * the watch writes one item per chunk, with the encoded chunk as an asset. Deleting a chunk item is the phone's
 * receipt: the watch then deletes its copy.
 */
public final class DataLayer {
    public static final String CONFIG_PATH = "/careloop/config";
    public static final String CHUNK_PREFIX = "/careloop/chunk/";
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_CONFIG = "config";   // WatchConfig.toJson() as a string
    public static final String KEY_WIPE = "wipe";
    public static final String KEY_CHUNK = "chunk";

    private DataLayer() {}

    /** A chunk's name on both sides (its file and its item): the client id with ':' made file-safe. */
    public static String chunkName(String clientId) {
        return clientId.replace(':', '_');
    }

    /** The chunk's start in epoch milliseconds, from its name, or -1 when it is not one. */
    public static long startOf(String name) {
        String[] p = name.split("_");
        if (p.length != 4 || !"watch".equals(p[0])) return -1;
        try {
            return Long.parseLong(p[1]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
