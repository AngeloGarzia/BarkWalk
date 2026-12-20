package com.barkwalk.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.barkwalk.storage.WebImageDtos.DownloadedWebImage;
import com.barkwalk.storage.WebImageDtos.WebImageHit;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
        client = new WikimediaImageClient(builder);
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

    // Parse une réponse de recherche et ignore les formats non photo.
    @Test
    void search_keepsJpegHits() {
        server.expect(requestTo(Matchers.containsString("commons.wikimedia.org/w/api.php")))
                .andExpect(header("User-Agent", Matchers.containsString("BarkWalk")))
                .andRespond(withSuccess(searchJson(), MediaType.APPLICATION_JSON));

        List<WebImageHit> hits = client.search("parc chiens", 8);

        assertThat(hits).hasSize(1);
        assertThat(hits.getFirst().pageTitle()).isEqualTo("File:Parc chiens.jpg");
        assertThat(hits.getFirst().thumbUrl()).contains("thumb.wikimedia.org");
        assertThat(hits.getFirst().license()).isEqualTo("CC BY-SA 4.0");
        server.verify();
    }

    // Télécharge une image Commons sous la limite de 5 Mo.
    @Test
    void downloadForImport_fetchesAllowlistedJpeg() {
        server.expect(requestTo(Matchers.containsString("titles=")))
                .andRespond(withSuccess(infoJson(1200), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://upload.wikimedia.org/wikipedia/commons/p.jpg"))
                .andRespond(withSuccess(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01}, MediaType.IMAGE_JPEG));

        DownloadedWebImage downloaded = client.downloadForImport("File:Parc.jpg");

        assertThat(downloaded.bytes()).startsWith((byte) 0xFF, (byte) 0xD8);
        assertThat(downloaded.caption()).contains("Wikimedia Commons");
        server.verify();
    }

    private static String searchJson() {
        return """
                {
                  "query": {
                    "pages": [
                      {
                        "title": "File:Parc chiens.jpg",
                        "imageinfo": [{
                          "url": "https://upload.wikimedia.org/wikipedia/commons/p.jpg",
                          "thumburl": "https://thumb.wikimedia.org/wikipedia/commons/thumb/p.jpg",
                          "mime": "image/jpeg",
                          "size": 1200,
                          "extmetadata": {
                            "LicenseShortName": { "value": "CC BY-SA 4.0" },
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
                """;
    }

    private static String infoJson(long size) {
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
                        "extmetadata": {
                          "LicenseShortName": { "value": "CC0" },
                          "Artist": { "value": "Bob" }
                        }
                      }]
                    }]
                  }
                }
                """.formatted(size);
    }
}
