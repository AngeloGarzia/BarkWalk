package com.barkwalk.storage;

import com.barkwalk.storage.WebImageDtos.DownloadedWebImage;
import com.barkwalk.storage.WebImageDtos.WebImageHit;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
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
    private static final Set<String> ALLOWED_HOSTS = Set.of(
            "upload.wikimedia.org",
            "thumb.wikimedia.org");
    private static final Set<String> ALLOWED_MIME = Set.of("image/jpeg", "image/png");
    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final long MAX_THUMB_BYTES = 2L * 1024 * 1024;
    private static final int IMPORT_THUMB_WIDTH = 1600;
    private static final int SEARCH_THUMB_WIDTH = 480;
    private static final int SEARCH_THUMB_MAX_SIDE = 800;
    private static final int MAX_REDIRECTS = 3;

    private final RestClient restClient;

    @Autowired
    public WikimediaImageClient(
            RestClient.Builder restClientBuilder,
            @Value("${barkwalk.app.public-url}") String publicUrl,
            @Value("${wikimedia.contact-email:}") String contactEmail) {
        this(noRedirectClient(restClientBuilder, userAgent(publicUrl, contactEmail)));
    }

    WikimediaImageClient(RestClient restClient) {
        this.restClient = restClient;
    }

    static RestClient noRedirectClient(RestClient.Builder builder, String userAgent) {
        HttpClient httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(8))
                .build();
        return builder.requestFactory(new JdkClientHttpRequestFactory(httpClient))
                .defaultHeader("User-Agent", userAgent)
                .defaultHeader("Api-User-Agent", userAgent)
                .build();
    }

    static String userAgent(String publicUrl, String contactEmail) {
        String domain = publicUrl == null || publicUrl.isBlank() ? "https://localhost" : publicUrl.trim();
        String contact = contactEmail == null || contactEmail.isBlank() ? "unspecified" : contactEmail.trim();
        return "BarkWalk/1.0 (" + domain + "; " + contact + ")";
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

    // Télécharge une vignette allowlistée pour l'affichage dans la modale.
    public WebImageDtos.WebImageThumb downloadThumb(String rawUrl) {
        if (rawUrl != null && rawUrl.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "URL image invalide");
        }
        byte[] bytes = downloadBytes(rawUrl, MAX_THUMB_BYTES);
        if (bytes.length > MAX_THUMB_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image trop lourde");
        }
        if (looksLikeWebp(bytes)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Format non pris en charge");
        }
        String mime = detectImageMime(bytes);
        if (mime == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Format non pris en charge");
        }
        requireCompatibleSide(bytes, SEARCH_THUMB_MAX_SIDE);
        return new WebImageDtos.WebImageThumb(bytes, mime);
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
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Format non pris en charge");
        }
        requireFreeLicense(info);
        String downloadUrl = pickDownloadUrl(info);
        byte[] bytes = downloadBytes(downloadUrl, MAX_IMAGE_BYTES);
        if (looksLikeWebp(bytes)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Format non pris en charge");
        }
        requireCompatibleSide(bytes, ImageSanitizer.MAX_DECODE_SIDE);
        return new DownloadedWebImage(
                bytes,
                captionOf(page.title(), info),
                sourceUrl(page.title(), info),
                stripHtml(metaValue(info, "Artist")),
                licenseShortName(info),
                licenseUrl(info));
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

    static boolean isFreeLicense(String shortName) {
        if (shortName == null || shortName.isBlank()) {
            return false;
        }
        String normalized = shortName.toUpperCase(Locale.ROOT)
                .replace('_', ' ')
                .replace('-', ' ')
                .replaceAll("\\s+", " ")
                .trim();
        if (normalized.contains("FAIR USE")
                || normalized.contains("NC")
                || normalized.contains("ND")
                || normalized.contains("ALL RIGHTS")) {
            return false;
        }
        if (normalized.equals("CC0")
                || normalized.startsWith("CC0 ")
                || normalized.equals("CC ZERO")
                || normalized.contains("PUBLIC DOMAIN")
                || normalized.contains("DOMAINE PUBLIC")
                || normalized.equals("PD")
                || normalized.startsWith("PD ")) {
            return true;
        }
        if (normalized.startsWith("CC BY SA") || normalized.equals("CC BY SA")) {
            return true;
        }
        return normalized.equals("CC BY") || normalized.startsWith("CC BY ");
    }

    private WikiApiResponse getJson(URI uri) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            WikiApiResponse body;
            try {
                body = restClient.get().uri(uri).retrieve().body(WikiApiResponse.class);
            } catch (RestClientException ex) {
                log.warn("Wikimedia API unavailable: {}", sanitizeLog(ex.getMessage()));
                if (attempt < 2) {
                    continue;
                }
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Recherche d'images indisponible");
            }
            if (body != null && body.error() != null) {
                log.warn("Wikimedia API error: {}", sanitizeLog(body.error().info()));
                if (attempt < 2) {
                    continue;
                }
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Recherche d'images indisponible");
            }
            return body;
        }
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Recherche d'images indisponible");
    }

    private byte[] downloadBytes(String rawUrl, long maxBytes) {
        return downloadBytes(requireAllowedImageUrl(rawUrl), 0, maxBytes);
    }

    private byte[] downloadBytes(URI current, int hop, long maxBytes) {
        if (hop > MAX_REDIRECTS) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Téléchargement de l'image impossible");
        }
        int readLimit = (int) Math.min(maxBytes, Integer.MAX_VALUE - 1L) + 1;
        try {
            byte[] bytes = restClient.get().uri(current).exchange((request, response) -> {
                int status = response.getStatusCode().value();
                if (status >= 300 && status < 400) {
                    throw new RedirectSignal(response.getHeaders().getFirst("Location"));
                }
                if (!response.getStatusCode().is2xxSuccessful()) {
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Téléchargement de l'image impossible");
                }
                try (InputStream in = response.getBody()) {
                    if (in == null) {
                        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Téléchargement de l'image impossible");
                    }
                    byte[] data = in.readNBytes(readLimit);
                    if (data.length > maxBytes) {
                        String message = maxBytes <= MAX_THUMB_BYTES ? "Image trop lourde" : "Image trop lourde (max 5 Mo)";
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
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
        } catch (RedirectSignal redirect) {
            URI next = resolveRedirect(current, redirect.location);
            requireAllowedImageUrl(next.toString());
            return downloadBytes(next, hop + 1, maxBytes);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (RestClientException ex) {
            if (ex.getCause() instanceof RedirectSignal redirect) {
                URI next = resolveRedirect(current, redirect.location);
                requireAllowedImageUrl(next.toString());
                return downloadBytes(next, hop + 1, maxBytes);
            }
            log.warn("Wikimedia download failed: {}", sanitizeLog(ex.getMessage()));
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Téléchargement de l'image impossible");
        }
    }

    static URI resolveRedirect(URI from, String location) {
        if (location == null || location.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source d'image non autorisée");
        }
        URI resolved = from.resolve(location.trim());
        return resolved;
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
                .queryParam("iiprop", "url|mime|size|extmetadata|descriptionurl")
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
                .queryParam("iiprop", "url|mime|size|extmetadata|descriptionurl")
                .queryParam("iiurlwidth", width)
                .build()
                .encode()
                .toUri();
    }

    private static WebImageHit toHit(WikiPage page) {
        WikiImageInfo info = firstInfo(page);
        if (info == null || !isAllowedMime(info.mime()) || !isFreeLicense(licenseShortName(info))) {
            return null;
        }
        String thumb = compatibleSearchThumbUrl(info);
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
                licenseShortName(info),
                stripHtml(metaValue(info, "Artist")));
    }

    private static WikiImageInfo firstInfo(WikiPage page) {
        if (page == null || page.imageinfo() == null || page.imageinfo().isEmpty()) {
            return null;
        }
        return page.imageinfo().getFirst();
    }

    private static String pickDownloadUrl(WikiImageInfo info) {
        String thumb = compatibleImportThumbUrl(info);
        if (thumb != null && !thumb.isBlank()) {
            return thumb;
        }
        if (isCompatibleOriginal(info)) {
            return info.url();
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image de taille incompatible");
    }

    static String jpegThumbUrl(WikiImageInfo info) {
        return compatibleImportThumbUrl(info);
    }

    static String compatibleSearchThumbUrl(WikiImageInfo info) {
        String thumb = jpegOrPngThumbUrl(info);
        if (thumb == null) {
            return isCompatibleOriginal(info, SEARCH_THUMB_MAX_SIDE) ? info.url() : null;
        }
        if (info.thumbwidth() != null && info.thumbwidth() > SEARCH_THUMB_MAX_SIDE) {
            return null;
        }
        if (info.thumbheight() != null && info.thumbheight() > SEARCH_THUMB_MAX_SIDE) {
            return null;
        }
        if (!looksLikeThumbUrl(thumb) && !isCompatibleOriginal(info, SEARCH_THUMB_MAX_SIDE)) {
            return null;
        }
        return thumb;
    }

    private static String compatibleImportThumbUrl(WikiImageInfo info) {
        String thumb = jpegOrPngThumbUrl(info);
        if (thumb == null) {
            return null;
        }
        if (info.thumbwidth() != null && info.thumbwidth() > IMPORT_THUMB_WIDTH + 200) {
            return null;
        }
        if (info.thumbheight() != null && info.thumbheight() > IMPORT_THUMB_WIDTH + 200) {
            return null;
        }
        return thumb;
    }

    private static String jpegOrPngThumbUrl(WikiImageInfo info) {
        String thumb = info.thumburl();
        if (thumb == null || thumb.isBlank()) {
            return null;
        }
        String lower = thumb.toLowerCase(Locale.ROOT);
        if (lower.contains(".webp")) {
            String rewritten = thumb.replaceAll("(?i)\\.webp(\\?.*)?$", ".jpg$1");
            return rewritten.equals(thumb) ? null : rewritten;
        }
        return thumb;
    }

    private static boolean looksLikeThumbUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains("/thumb/") || lower.contains("thumb.wikimedia.org");
    }

    private static boolean isCompatibleOriginal(WikiImageInfo info) {
        return isCompatibleOriginal(info, ImageSanitizer.MAX_SIDE);
    }

    private static boolean isCompatibleOriginal(WikiImageInfo info, int maxSide) {
        if (info.url() == null || info.url().isBlank() || !isAllowedMime(info.mime())) {
            return false;
        }
        long size = info.size() == null ? Long.MAX_VALUE : info.size();
        if (size <= 0 || size > MAX_IMAGE_BYTES) {
            return false;
        }
        Integer width = info.width();
        Integer height = info.height();
        return width != null && height != null && width > 0 && height > 0 && width <= maxSide && height <= maxSide;
    }

    private static void requireCompatibleSide(byte[] bytes, int maxSide) {
        try (var input = javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
            if (input == null) {
                return;
            }
            var readers = javax.imageio.ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return;
            }
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width > maxSide || height > maxSide) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image de taille incompatible");
                }
            } finally {
                reader.dispose();
            }
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ignored) {
            // Dimensions illisibles : le stockage pourra encore refuser le fichier.
        }
    }

    private static boolean isAllowedMime(String mime) {
        return mime != null && ALLOWED_MIME.contains(mime.toLowerCase(Locale.ROOT));
    }

    private static void requireFreeLicense(WikiImageInfo info) {
        if (!isFreeLicense(licenseShortName(info))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Licence non libre");
        }
    }

    private static String licenseShortName(WikiImageInfo info) {
        String shortName = metaValue(info, "LicenseShortName");
        if (shortName != null && !shortName.isBlank()) {
            return stripHtml(shortName);
        }
        return stripHtml(metaValue(info, "License"));
    }

    private static String licenseUrl(WikiImageInfo info) {
        String url = metaValue(info, "LicenseUrl");
        if (url == null || url.isBlank()) {
            return null;
        }
        String trimmed = url.trim();
        return trimmed.startsWith("https://") ? trimmed : null;
    }

    private static String sourceUrl(String pageTitle, WikiImageInfo info) {
        if (info.descriptionurl() != null && info.descriptionurl().startsWith("https://commons.wikimedia.org/")) {
            return info.descriptionurl();
        }
        String title = pageTitle == null ? "" : pageTitle.trim().replace(' ', '_');
        return "https://commons.wikimedia.org/wiki/" + title;
    }

    static String captionOf(String pageTitle, WikiImageInfo info) {
        String title = pageTitle == null ? "" : pageTitle;
        if (title.regionMatches(true, 0, "File:", 0, 5)) {
            title = title.substring(5);
        }
        String license = licenseShortName(info);
        String licenseLink = licenseUrl(info);
        String artist = stripHtml(metaValue(info, "Artist"));
        String source = sourceUrl(pageTitle, info);
        StringBuilder caption = new StringBuilder(title);
        if (artist != null && !artist.isBlank()) {
            caption.append(" · ").append(artist);
        }
        if (license != null && !license.isBlank()) {
            caption.append(" · ").append(license);
        }
        if (licenseLink != null) {
            caption.append(" · ").append(licenseLink);
        }
        if (source != null) {
            caption.append(" · ").append(source);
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

    static String detectImageMime(byte[] bytes) {
        if (bytes == null || bytes.length < 3) {
            return null;
        }
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 'P'
                && bytes[2] == 'N'
                && bytes[3] == 'G'
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return "image/png";
        }
        return null;
    }

    private static boolean looksLikeWebp(byte[] bytes) {
        return bytes != null
                && bytes.length >= 12
                && bytes[0] == 'R'
                && bytes[1] == 'I'
                && bytes[2] == 'F'
                && bytes[3] == 'F'
                && bytes[8] == 'W'
                && bytes[9] == 'E'
                && bytes[10] == 'B'
                && bytes[11] == 'P';
    }

    private static String sanitizeLog(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\r', '_').replace('\n', '_');
    }

    private static final class RedirectSignal extends RuntimeException {
        private final String location;

        private RedirectSignal(String location) {
            super("redirect");
            this.location = location;
        }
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
            Integer width,
            Integer height,
            Integer thumbwidth,
            Integer thumbheight,
            String descriptionurl,
            Map<String, WikiMeta> extmetadata) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WikiMeta(Object value) {}
}
