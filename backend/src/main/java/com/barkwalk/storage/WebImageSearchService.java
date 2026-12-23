package com.barkwalk.storage;

import com.barkwalk.storage.WebImageDtos.WebImageHit;
import com.barkwalk.storage.WebImageDtos.WebImageThumb;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

// Recherche d'images web pour les photos d'accroche (Wikimedia Commons).
@Service
public class WebImageSearchService {
    private static final int DEFAULT_LIMIT = 24;
    static final Duration THUMB_TTL = Duration.ofMinutes(30);

    private final WikimediaImageClient wikimediaImageClient;
    private final StorageService storageService;
    private final WebImageThumbCache thumbCache;

    public WebImageSearchService(WikimediaImageClient wikimediaImageClient, StorageService storageService) {
        this.wikimediaImageClient = wikimediaImageClient;
        this.storageService = storageService;
        this.thumbCache = new WebImageThumbCache();
    }

    public List<WebImageHit> search(String rawQuery) {
        List<WebImageHit> hits = wikimediaImageClient.search(sanitizeQuery(rawQuery), DEFAULT_LIMIT);
        List<WebImageHit> signed = new ArrayList<>(hits.size());
        for (WebImageHit hit : hits) {
            signed.add(new WebImageHit(
                    hit.pageTitle(),
                    hit.title(),
                    signedThumbUrl(hit.thumbUrl()),
                    hit.license(),
                    hit.artist()));
        }
        return signed;
    }

    public WebImageThumb thumb(String url, Long exp, String sig) {
        storageService.assertValidWebThumbSignature(url, exp, sig);
        WebImageThumb cached = thumbCache.get(url);
        if (cached != null) {
            return cached;
        }
        WebImageThumb downloaded = wikimediaImageClient.downloadThumb(url);
        thumbCache.put(url, downloaded);
        return downloaded;
    }

    String signedThumbUrl(String thumbUrl) {
        long exp = Instant.now().getEpochSecond() + THUMB_TTL.toSeconds();
        String sig = storageService.signWebThumb(thumbUrl, exp);
        return "/api/web-images/thumb?url="
                + URLEncoder.encode(thumbUrl, StandardCharsets.UTF_8)
                + "&exp="
                + exp
                + "&sig="
                + sig;
    }

    static String sanitizeQuery(String rawQuery) {
        if (rawQuery == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Recherche requise");
        }
        String query = rawQuery.trim().replaceAll("\\s+", " ");
        if (query.length() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Saisissez au moins 2 caractères");
        }
        if (query.length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Recherche trop longue");
        }
        return query;
    }
}
