package com.barkwalk.storage;

import com.barkwalk.storage.WebImageDtos.DownloadedWebImage;
import com.barkwalk.storage.WebImageDtos.WebImageHit;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

// Client Wikimedia Commons : recherche d'images libres et téléchargement HTTPS allowlisté.
@Component
public class WikimediaImageClient {
    private static final Logger log = LoggerFactory.getLogger(WikimediaImageClient.class);
    private static final String API = "https://commons.wikimedia.org/w/api.php";
    private static final String USER_AGENT = "BarkWalk/1.0 (https://barkwalk.fr; contact@barkwalk.fr)";
    private static final Set<String> ALLOWED_HOSTS = Set.of(
            "upload.wikimedia.org",
            "thumb.wikimedia.org");
    private static final Set<String> ALLOWED_MIME = Set.of("image/jpeg", "image/png", "image/webp");
    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final int IMPORT_THUMB_WIDTH = 1600;
    private static final int SEARCH_THUMB_WIDTH = 480;

    private final RestClient restClient;

    public WikimediaImageClient(RestClient.Builder restClientBuilder) {
        this.restClient = restClientBuilder
                .defaultHeader("User-Agent", USER_AGENT)
                .defaultHeader("Api-User-Agent", USER_AGENT)
                .build();
    }

    public List<WebImageHit> search(String query, int limit) {
        int capped = Math.max(1, Math.min(limit, 24));
        try {
            List<WebImageHit> hits = hitsFrom(getJson(searchUri(query, capped)));
            if (!hits.isEmpty()) {
                return hits;
            }
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode() != HttpStatus.BAD_GATEWAY) {
                throw ex;
            }
            log.warn("Wikimedia generator search unavailable, falling back to list=search");
        }
        return hitsFrom(searchByTitleList(query, capped));
    }

    public DownloadedWebImage downloadForImport(String pageTitle) {
        String title = requireFileTitle(pageTitle);
        WikiApiResponse body = getJson(imageInfoUri(title, IMPORT_THUMB_WIDTH));
        if (body == null || body.query() == null || body.query().pages() == null || body.query().pages().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image introuvable sur Wikimedia Commons");
        }
        WikiPage page = body.query().pages().getFirst();
        WikiImageInfo info = firstInfo(page);
        if (info == null || !isAllowedMime(info.mime())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Formats acceptés : JPEG, PNG, WebP");
        }
        String downloadUrl = pickDownloadUrl(info);
        byte[] bytes = downloadBytes(downloadUrl);
        return new DownloadedWebImage(bytes, captionOf(page.title(), info));
    }

    static URI requireAllowedImageUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "URL image manquante");
        }
        URI uri;
        try {
            uri = URI.create(raw.trim());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "URL image invalide");
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || uri.getUserInfo() != null
                || !ALLOWED_HOSTS.contains(host)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source d'image non autorisée");
        }
        return uri;
    }

    static String requireFileTitle(String pageTitle) {
        if (pageTitle == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Titre d'image requis");
        }
        String title = pageTitle.trim();
        if (title.length() < 6 || title.length() > 240 || !title.regionMatches(true, 0, "File:", 0, 5)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Titre d'image invalide");
        }
        if (title.indexOf('\n') >= 0 || title.indexOf('\r') >= 0 || title.contains("|") || title.contains("..")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Titre d'image invalide");
        }
        return title;
    }

    private WikiApiResponse getJson(URI uri) {
        for (int attempt = 1; attempt <= 3; attempt++) {
            WikiApiResponse body;
            try {
                body = restClient.get().uri(uri).retrieve().body(WikiApiResponse.class);
            } catch (RestClientException ex) {
                log.warn("Wikimedia API unavailable: {}", sanitizeLog(ex.getMessage()));
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Recherche d'images indisponible");
            }
            if (body != null && body.error() != null) {
                log.warn("Wikimedia API error: {}", sanitizeLog(body.error().info()));
                if (isBusy(body.error()) && attempt < 3) {
                    sleepQuietly(400L * attempt);
                    continue;
                }
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Recherche d'images indisponible");
            }
            return body;
        }
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Recherche d'images indisponible");
    }

    private static boolean isBusy(WikiError error) {
        return error != null
                && error.code() != null
                && error.code().toLowerCase(Locale.ROOT).contains("too-busy");
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private byte[] downloadBytes(String rawUrl) {
        URI uri = requireAllowedImageUrl(rawUrl);
        try {
            byte[] bytes = restClient.get().uri(uri).exchange((request, response) -> {
                if (!response.getStatusCode().is2xxSuccessful()) {
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Téléchargement de l'image impossible");
                }
                try (InputStream in = response.getBody()) {
                    if (in == null) {
                        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Téléchargement de l'image impossible");
                    }
                    byte[] data = in.readNBytes((int) MAX_IMAGE_BYTES + 1);
                    if (data.length > MAX_IMAGE_BYTES) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image trop lourde (max 5 Mo)");
                    }
                    return data;
                } catch (IOException ex) {
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Téléchargement de l'image impossible");
                }
            });
            if (bytes == null || bytes.length == 0) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Téléchargement de l'image impossible");
            }
            return bytes;
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (RestClientException ex) {
            log.warn("Wikimedia download failed: {}", sanitizeLog(ex.getMessage()));
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Téléchargement de l'image impossible");
        }
    }

    private WikiApiResponse searchByTitleList(String query, int limit) {
        WikiApiResponse listed = getJson(listSearchUri(query, limit));
        if (listed == null
                || listed.query() == null
                || listed.query().search() == null
                || listed.query().search().isEmpty()) {
            return listed;
        }
        String titles = listed.query().search().stream()
                .map(WikiSearchItem::title)
                .filter(title -> title != null && !title.isBlank())
                .reduce((left, right) -> left + "|" + right)
                .orElse("");
        if (titles.isBlank()) {
            return listed;
        }
        return getJson(imageInfoUri(titles, SEARCH_THUMB_WIDTH));
    }

    private static List<WebImageHit> hitsFrom(WikiApiResponse body) {
        if (body == null || body.query() == null || body.query().pages() == null) {
            return List.of();
        }
        List<WebImageHit> hits = new ArrayList<>();
        for (WikiPage page : body.query().pages()) {
            WebImageHit hit = toHit(page);
            if (hit != null) {
                hits.add(hit);
            }
        }
        return hits;
    }

    private static URI searchUri(String query, int limit) {
        return UriComponentsBuilder.fromUriString(API)
                .queryParam("action", "query")
                .queryParam("format", "json")
                .queryParam("formatversion", "2")
                .queryParam("generator", "search")
                .queryParam("gsrsearch", query + " filetype:bitmap")
                .queryParam("gsrnamespace", "6")
                .queryParam("gsrlimit", limit)
                .queryParam("prop", "imageinfo")
                .queryParam("iiprop", "url|mime|size|extmetadata")
                .queryParam("iiurlwidth", SEARCH_THUMB_WIDTH)
                .build()
                .encode()
                .toUri();
    }

    private static URI listSearchUri(String query, int limit) {
        return UriComponentsBuilder.fromUriString(API)
                .queryParam("action", "query")
                .queryParam("format", "json")
                .queryParam("formatversion", "2")
                .queryParam("list", "search")
                .queryParam("srsearch", query + " filetype:bitmap")
                .queryParam("srnamespace", "6")
                .queryParam("srlimit", limit)
                .build()
                .encode()
                .toUri();
    }

    private static URI imageInfoUri(String title, int width) {
        return UriComponentsBuilder.fromUriString(API)
                .queryParam("action", "query")
                .queryParam("format", "json")
                .queryParam("formatversion", "2")
                .queryParam("titles", title)
                .queryParam("prop", "imageinfo")
                .queryParam("iiprop", "url|mime|size|extmetadata")
                .queryParam("iiurlwidth", width)
                .build()
                .encode()
                .toUri();
    }

    private static WebImageHit toHit(WikiPage page) {
        WikiImageInfo info = firstInfo(page);
        if (info == null || !isAllowedMime(info.mime())) {
            return null;
        }
        String thumb = info.thumburl() != null && !info.thumburl().isBlank() ? info.thumburl() : info.url();
        if (thumb == null || thumb.isBlank()) {
            return null;
        }
        try {
            requireAllowedImageUrl(thumb);
        } catch (ResponseStatusException ex) {
            return null;
        }
        String title = page.title() == null ? "" : page.title();
        String display = title.regionMatches(true, 0, "File:", 0, 5) ? title.substring(5) : title;
        return new WebImageHit(
                title,
                display,
                thumb,
                metaValue(info, "LicenseShortName"),
                stripHtml(metaValue(info, "Artist")));
    }

    private static WikiImageInfo firstInfo(WikiPage page) {
        if (page == null || page.imageinfo() == null || page.imageinfo().isEmpty()) {
            return null;
        }
        return page.imageinfo().getFirst();
    }

    private static String pickDownloadUrl(WikiImageInfo info) {
        long size = info.size() == null ? Long.MAX_VALUE : info.size();
        if (size > 0 && size <= MAX_IMAGE_BYTES && info.url() != null && !info.url().isBlank()) {
            return info.url();
        }
        if (info.thumburl() != null && !info.thumburl().isBlank()) {
            return info.thumburl();
        }
        if (info.url() != null && !info.url().isBlank()) {
            return info.url();
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "URL image manquante");
    }

    private static boolean isAllowedMime(String mime) {
        return mime != null && ALLOWED_MIME.contains(mime.toLowerCase(Locale.ROOT));
    }

    private static String captionOf(String pageTitle, WikiImageInfo info) {
        String title = pageTitle == null ? "" : pageTitle;
        if (title.regionMatches(true, 0, "File:", 0, 5)) {
            title = title.substring(5);
        }
        String license = metaValue(info, "LicenseShortName");
        String artist = stripHtml(metaValue(info, "Artist"));
        StringBuilder caption = new StringBuilder(title);
        if (license != null && !license.isBlank()) {
            caption.append(" · ").append(license);
        }
        if (artist != null && !artist.isBlank()) {
            caption.append(" · ").append(artist);
        }
        caption.append(" · Wikimedia Commons");
        String value = caption.toString().replaceAll("\\s+", " ").trim();
        return value.length() <= 240 ? value : value.substring(0, 240);
    }

    private static String metaValue(WikiImageInfo info, String key) {
        if (info.extmetadata() == null) {
            return null;
        }
        WikiMeta meta = info.extmetadata().get(key);
        if (meta == null || meta.value() == null) {
            return null;
        }
        return String.valueOf(meta.value());
    }

    private static String stripHtml(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        return value.replaceAll("<[^>]*>", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String sanitizeLog(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\r', '_').replace('\n', '_');
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WikiApiResponse(WikiError error, WikiQuery query) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WikiError(String code, String info) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WikiQuery(List<WikiPage> pages, List<WikiSearchItem> search) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WikiSearchItem(String title) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WikiPage(String title, List<WikiImageInfo> imageinfo) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WikiImageInfo(
            String url,
            String thumburl,
            String mime,
            Long size,
            Map<String, WikiMeta> extmetadata) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WikiMeta(Object value) {}
}
