package com.barkwalk.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

    @InjectMocks
    private WebImageSearchService webImageSearchService;

    // Normalise la requête avant d'interroger Commons.
    @Test
    void search_sanitizesQuery() {
        WebImageHit hit = new WebImageHit("File:A.jpg", "A.jpg", "https://thumb.wikimedia.org/a.jpg", "CC0", "A");
        when(wikimediaImageClient.search("parc chiens", 24)).thenReturn(List.of(hit));

        assertThat(webImageSearchService.search("  parc   chiens ")).containsExactly(hit);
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
