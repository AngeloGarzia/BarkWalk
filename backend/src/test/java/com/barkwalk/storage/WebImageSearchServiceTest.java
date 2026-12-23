package com.barkwalk.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.storage.WebImageDtos.WebImageHit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class WebImageSearchServiceTest {

    @Mock
    private WikimediaImageClient wikimediaImageClient;

    @Mock
    private StorageService storageService;

    @InjectMocks
    private WebImageSearchService webImageSearchService;

    // Normalise la requête avant d'interroger Commons et signe la vignette.
    @Test
    void search_sanitizesQueryAndSignsThumb() {
        WebImageHit hit = new WebImageHit("File:A.jpg", "A.jpg", "https://thumb.wikimedia.org/a.jpg", "CC0", "A");
        when(wikimediaImageClient.search("parc chiens", 24)).thenReturn(List.of(hit));
        when(storageService.signWebThumb(eq("https://thumb.wikimedia.org/a.jpg"), anyLong())).thenReturn("signed");

        List<WebImageHit> hits = webImageSearchService.search("  parc   chiens ");

        assertThat(hits).hasSize(1);
        assertThat(hits.getFirst().pageTitle()).isEqualTo("File:A.jpg");
        assertThat(hits.getFirst().thumbUrl())
                .startsWith("/api/web-images/thumb?")
                .contains("url=https%3A%2F%2Fthumb.wikimedia.org%2Fa.jpg")
                .contains("exp=")
                .contains("sig=signed");
        verify(wikimediaImageClient).search("parc chiens", 24);
    }

    // Refuse une recherche trop courte.
    @Test
    void search_rejectsShortQuery() {
        assertThatThrownBy(() -> webImageSearchService.search("a"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
