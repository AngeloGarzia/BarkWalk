package com.barkwalk.storage;

import com.barkwalk.storage.WebImageDtos.WebImageThumb;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

// Cache mémoire LRU des vignettes Wikimedia déjà téléchargées.
final class WebImageThumbCache {
    static final int MAX_ENTRIES = 200;
    static final long MAX_BYTES = 20L * 1024 * 1024;
    static final Duration TTL = Duration.ofHours(6);

    private final Map<String, Entry> entries = new LinkedHashMap<>(32, 0.75f, true);
    private long totalBytes;

    synchronized WebImageThumb get(String url) {
        evictExpired(Instant.now());
        Entry entry = entries.get(url);
        if (entry == null) {
            return null;
        }
        if (entry.expiresAt().isBefore(Instant.now())) {
            remove(url);
            return null;
        }
        return entry.thumb();
    }

    synchronized void put(String url, WebImageThumb thumb) {
        if (url == null || thumb == null || thumb.bytes() == null) {
            return;
        }
        long size = thumb.bytes().length;
        if (size <= 0 || size > MAX_BYTES) {
            return;
        }
        evictExpired(Instant.now());
        if (entries.containsKey(url)) {
            remove(url);
        }
        entries.put(url, new Entry(thumb, Instant.now().plus(TTL)));
        totalBytes += size;
        evictOverflow();
    }

    private synchronized void evictExpired(Instant now) {
        var iterator = entries.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Entry> item = iterator.next();
            if (!item.getValue().expiresAt().isBefore(now)) {
                continue;
            }
            totalBytes -= item.getValue().thumb().bytes().length;
            iterator.remove();
        }
        if (totalBytes < 0) {
            totalBytes = 0;
        }
    }

    private synchronized void evictOverflow() {
        var iterator = entries.entrySet().iterator();
        while (iterator.hasNext() && (entries.size() > MAX_ENTRIES || totalBytes > MAX_BYTES)) {
            Map.Entry<String, Entry> eldest = iterator.next();
            totalBytes -= eldest.getValue().thumb().bytes().length;
            iterator.remove();
        }
        if (totalBytes < 0) {
            totalBytes = 0;
        }
    }

    private synchronized void remove(String url) {
        Entry removed = entries.remove(url);
        if (removed != null) {
            totalBytes -= removed.thumb().bytes().length;
            if (totalBytes < 0) {
                totalBytes = 0;
            }
        }
    }

    private record Entry(WebImageThumb thumb, Instant expiresAt) {}
}
