package com.barkwalk.storage.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.barkwalk.storage.WebImageDtos.WebImageHit;
import com.barkwalk.storage.WebImageDtos.WebImageThumb;
import com.barkwalk.storage.WebImageSearchService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
class WebImageControllerTest {

    @Mock
    private WebImageSearchService webImageSearchService;

    @InjectMocks
    private WebImageController webImageController;

    // Délègue la recherche d'images web au service.
    @Test
    void search_delegatesToService() {
        WebImageHit hit = new WebImageHit("File:A.jpg", "A.jpg", "https://thumb.wikimedia.org/a.jpg", "CC0", "A");
        when(webImageSearchService.search("parc")).thenReturn(List.of(hit));
        assertThat(webImageController.search("parc")).containsExactly(hit);
    }

    // Renvoie les octets de la vignette avec le type image détecté.
    @Test
    void thumb_returnsImageBytes() {
        byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01};
        when(webImageSearchService.thumb("https://thumb.wikimedia.org/a.jpg"))
                .thenReturn(new WebImageThumb(jpeg, "image/jpeg"));

        ResponseEntity<byte[]> response = webImageController.thumb("https://thumb.wikimedia.org/a.jpg");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).hasToString("image/jpeg");
        assertThat(response.getBody()).isEqualTo(jpeg);
    }
}
