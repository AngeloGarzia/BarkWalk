package com.barkwalk.storage;

import com.barkwalk.storage.WebImageDtos.WebImageHit;
import com.barkwalk.storage.WebImageDtos.WebImageThumb;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

// Recherche d'images web pour les photos d'accroche (Wikimedia Commons).
@Service
public class WebImageSearchService {
    private static final int DEFAULT_LIMIT = 24;

    private final WikimediaImageClient wikimediaImageClient;

    public WebImageSearchService(WikimediaImageClient wikimediaImageClient) {
        this.wikimediaImageClient = wikimediaImageClient;
    }

    public List<WebImageHit> search(String rawQuery) {
        return wikimediaImageClient.search(sanitizeQuery(rawQuery), DEFAULT_LIMIT);
    }

    public WebImageThumb thumb(String url) {
        return wikimediaImageClient.downloadThumb(url);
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
