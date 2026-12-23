package com.barkwalk.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.barkwalk.storage.WebImageDtos.DownloadedWebImage;
import com.barkwalk.storage.WebImageDtos.WebImageHit;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class WikimediaImageClientTest {

    private WikimediaImageClient client;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new WikimediaImageClient(builder
                .defaultHeader("User-Agent", WikimediaImageClient.userAgent("http://localhost:4200", "dev@example.com"))
                .build());
    }

    // Autorise uniquement les hôtes HTTPS Wikimedia.
    @Test
    void requireAllowedImageUrl_acceptsWikimediaHosts() {
        assertThat(WikimediaImageClient.requireAllowedImageUrl(
                        "https://upload.wikimedia.org/wikipedia/commons/a.jpg")
                .getHost())
                .isEqualTo("upload.wikimedia.org");
        assertThat(WikimediaImageClient.requireAllowedImageUrl(
                        "https://thumb.wikimedia.org/wikipedia/commons/thumb/a.jpg")
                .getHost())
                .isEqualTo("thumb.wikimedia.org");
    }

    // Refuse HTTP, un autre hôte ou une URL avec identifiants.
    @Test
    void requireAllowedImageUrl_rejectsUnsafeUrls() {
        assertThatThrownBy(() -> WikimediaImageClient.requireAllowedImageUrl("http://upload.wikimedia.org/a.jpg"))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> WikimediaImageClient.requireAllowedImageUrl("https://evil.example/a.jpg"))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> WikimediaImageClient.requireAllowedImageUrl(
                        "https://user:pass@upload.wikimedia.org/a.jpg"))
                .isInstanceOf(ResponseStatusException.class);
    }

    // Le titre Commons doit commencer par File:.
    @Test
    void requireFileTitle_validatesCommonsTitle() {
        assertThat(WikimediaImageClient.requireFileTitle(" File:Parc.jpg ")).isEqualTo("File:Parc.jpg");
        assertThatThrownBy(() -> WikimediaImageClient.requireFileTitle("Parc.jpg"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void isFreeLicense_acceptsOnlyFreeLicenses() {
        assertThat(WikimediaImageClient.isFreeLicense("CC0")).isTrue();
        assertThat(WikimediaImageClient.isFreeLicense("Public domain")).isTrue();
        assertThat(WikimediaImageClient.isFreeLicense("CC BY 4.0")).isTrue();
        assertThat(WikimediaImageClient.isFreeLicense("CC BY-SA 4.0")).isTrue();
        assertThat(WikimediaImageClient.isFreeLicense("CC BY-NC 4.0")).isFalse();
        assertThat(WikimediaImageClient.isFreeLicense("CC BY-ND 4.0")).isFalse();
        assertThat(WikimediaImageClient.isFreeLicense("Fair use")).isFalse();
        assertThat(WikimediaImageClient.isFreeLicense(null)).isFalse();
    }

    // Parse une réponse de recherche et ignore les formats non photo.
    @Test
    void search_keepsJpegHits() {
        server.expect(requestTo(Matchers.containsString("commons.wikimedia.org/w/api.php")))
                .andExpect(header("User-Agent", Matchers.containsString("localhost:4200")))
                .andRespond(withSuccess(searchJson("CC BY-SA 4.0", "image/jpeg"), MediaType.APPLICATION_JSON));

        List<WebImageHit> hits = client.search("parc chiens", 8);

        assertThat(hits).hasSize(1);
        assertThat(hits.getFirst().pageTitle()).isEqualTo("File:Parc chiens.jpg");
        assertThat(hits.getFirst().thumbUrl()).contains("thumb.wikimedia.org");
        assertThat(hits.getFirst().license()).isEqualTo("CC BY-SA 4.0");
        server.verify();
    }

    @Test
    void search_skipsNonFreeLicense() {
        server.expect(requestTo(Matchers.containsString("commons.wikimedia.org/w/api.php")))
                .andRespond(withSuccess(searchJson("CC BY-NC 4.0", "image/jpeg"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(Matchers.containsString("list=search")))
                .andRespond(withSuccess("{\"query\":{\"search\":[]}}", MediaType.APPLICATION_JSON));

        assertThat(client.search("parc chiens", 8)).isEmpty();
        server.verify();
    }

    // Télécharge une image Commons sous la limite de 5 Mo.
    @Test
    void downloadForImport_fetchesAllowlistedJpeg() {
        server.expect(requestTo(Matchers.containsString("titles=")))
                .andRespond(withSuccess(infoJson(1200, "CC BY-SA 4.0"), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://thumb.wikimedia.org/wikipedia/commons/thumb/p.jpg"))
                .andRespond(withSuccess(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01}, MediaType.IMAGE_JPEG));

        DownloadedWebImage downloaded = client.downloadForImport("File:Parc.jpg");

        assertThat(downloaded.bytes()).startsWith((byte) 0xFF, (byte) 0xD8);
        assertThat(downloaded.caption()).contains("Wikimedia Commons");
        assertThat(downloaded.author()).isEqualTo("Bob");
        assertThat(downloaded.licenseShortName()).isEqualTo("CC BY-SA 4.0");
        assertThat(downloaded.licenseUrl()).isEqualTo("https://creativecommons.org/licenses/by-sa/4.0/");
        assertThat(downloaded.sourceUrl()).contains("commons.wikimedia.org");
        server.verify();
    }

    // Télécharge une vignette JPEG depuis un hôte Wikimedia autorisé.
    @Test
    void downloadThumb_fetchesAllowlistedJpeg() {
        server.expect(requestTo("https://thumb.wikimedia.org/wikipedia/commons/thumb/p.jpg"))
                .andRespond(withSuccess(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01}, MediaType.IMAGE_JPEG));

        var thumb = client.downloadThumb("https://thumb.wikimedia.org/wikipedia/commons/thumb/p.jpg");

        assertThat(thumb.contentType()).isEqualTo("image/jpeg");
        assertThat(thumb.bytes()).startsWith((byte) 0xFF, (byte) 0xD8);
        server.verify();
    }

    // Une vignette trop lourde est refusée sans lire au-delà de 2 Mo.
    @Test
    void downloadThumb_rejectsOversizedWithoutReadingPastLimit() {
        byte[] payload = new byte[(int) (2L * 1024 * 1024) + 8_192];
        payload[0] = (byte) 0xFF;
        payload[1] = (byte) 0xD8;
        payload[2] = (byte) 0xFF;
        CountingInputStream counting = new CountingInputStream(new ByteArrayInputStream(payload));
        server.expect(requestTo("https://thumb.wikimedia.org/wikipedia/commons/thumb/p.jpg"))
                .andRespond(request -> {
                    MockClientHttpResponse response = new MockClientHttpResponse(counting, HttpStatus.OK);
                    response.getHeaders().setContentType(MediaType.IMAGE_JPEG);
                    return response;
                });

        assertThatThrownBy(() -> client.downloadThumb("https://thumb.wikimedia.org/wikipedia/commons/thumb/p.jpg"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(counting.bytesRead()).isLessThanOrEqualTo((2L * 1024 * 1024) + 1);
        server.verify();
    }

    @Test
    void downloadThumb_rejectsForeignHost() {
        assertThatThrownBy(() -> client.downloadThumb("https://evil.example/a.jpg"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void downloadForImport_rejectsCcByNc() {
        server.expect(requestTo(Matchers.containsString("titles=")))
                .andRespond(withSuccess(infoJson(1200, "CC BY-NC 4.0"), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.downloadForImport("File:Parc.jpg"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(rse.getReason()).contains("Licence");
                });
        server.verify();
    }

    @Test
    void downloadForImport_rejectsRedirectToForeignHost() {
        server.expect(requestTo(Matchers.containsString("titles=")))
                .andRespond(withSuccess(infoJson(1200, "CC0"), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://thumb.wikimedia.org/wikipedia/commons/thumb/p.jpg"))
                .andRespond(withStatus(HttpStatus.FOUND)
                        .location(URI.create("https://evil.example/steal.jpg")));

        assertThatThrownBy(() -> client.downloadForImport("File:Parc.jpg"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        server.verify();
    }

    @Test
    void noRedirectClient_doesNotFollowRedirectToAnotherHost() throws Exception {
        AtomicInteger landed = new AtomicInteger();
        HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/start", exchange -> {
            exchange.getResponseHeaders().add("Location", "http://127.0.0.1:" + http.getAddress().getPort() + "/landed");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        http.createContext("/landed", exchange -> {
            landed.incrementAndGet();
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        http.start();
        try {
            RestClient restClient = WikimediaImageClient.noRedirectClient(RestClient.builder(), "BarkWalk-test");
            int status = restClient.get()
                    .uri("http://127.0.0.1:" + http.getAddress().getPort() + "/start")
                    .exchange((request, response) -> response.getStatusCode().value());
            assertThat(status).isEqualTo(302);
            assertThat(landed.get()).isZero();
        } finally {
            http.stop(0);
        }
    }

    private static final class CountingInputStream extends FilterInputStream {
        private long bytesRead;

        private CountingInputStream(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value >= 0) {
                bytesRead++;
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = super.read(buffer, offset, length);
            if (read > 0) {
                bytesRead += read;
            }
            return read;
        }

        long bytesRead() {
            return bytesRead;
        }
    }

    private static String searchJson(String license, String mime) {
        return """
                {
                  "query": {
                    "pages": [
                      {
                        "title": "File:Parc chiens.jpg",
                        "imageinfo": [{
                          "url": "https://upload.wikimedia.org/wikipedia/commons/p.jpg",
                          "thumburl": "https://thumb.wikimedia.org/wikipedia/commons/thumb/p.jpg",
                          "mime": "%s",
                          "size": 1200,
                          "descriptionurl": "https://commons.wikimedia.org/wiki/File:Parc_chiens.jpg",
                          "extmetadata": {
                            "LicenseShortName": { "value": "%s" },
                            "LicenseUrl": { "value": "https://creativecommons.org/licenses/by-sa/4.0/" },
                            "Artist": { "value": "<a href=\\"#\\">Alice</a>" }
                          }
                        }]
                      },
                      {
                        "title": "File:Skip.svg",
                        "imageinfo": [{
                          "url": "https://upload.wikimedia.org/wikipedia/commons/s.svg",
                          "mime": "image/svg+xml",
                          "size": 400
                        }]
                      }
                    ]
                  }
                }
                """.formatted(mime, license);
    }

    private static String infoJson(long size, String license) {
        return """
                {
                  "query": {
                    "pages": [{
                      "title": "File:Parc.jpg",
                      "imageinfo": [{
                        "url": "https://upload.wikimedia.org/wikipedia/commons/p.jpg",
                        "thumburl": "https://thumb.wikimedia.org/wikipedia/commons/thumb/p.jpg",
                        "mime": "image/jpeg",
                        "size": %d,
                        "descriptionurl": "https://commons.wikimedia.org/wiki/File:Parc.jpg",
                        "extmetadata": {
                          "LicenseShortName": { "value": "%s" },
                          "LicenseUrl": { "value": "https://creativecommons.org/licenses/by-sa/4.0/" },
                          "Artist": { "value": "Bob" }
                        }
                      }]
                    }]
                  }
                }
                """.formatted(size, license);
    }
}
