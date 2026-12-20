package com.barkwalk.storage.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.barkwalk.storage.WebImageDtos.WebImageHit;
import com.barkwalk.storage.WebImageSearchService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
}
