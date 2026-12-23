package com.barkwalk.storage.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.barkwalk.storage.StorageService;
import com.barkwalk.storage.WebImageDtos.WebImageHit;
import com.barkwalk.storage.WebImageDtos.WebImageThumb;
import com.barkwalk.storage.WebImageSearchService;
import com.barkwalk.storage.WikimediaImageClient;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class WebImageControllerTest {

    private static final String THUMB = "https://thumb.wikimedia.org/wikipedia/commons/thumb/p.jpg";
    private static final byte[] JPEG = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01};

    @TempDir
    Path tempDir;

    private StorageService storageService;
    private WikimediaImageClient wikimediaImageClient;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws Exception {
        storageService = new StorageService("bucket", 15, tempDir.toString(), "thumb-test-secret-key");
        wikimediaImageClient = org.mockito.Mockito.mock(WikimediaImageClient.class);
        WebImageSearchService service = new WebImageSearchService(wikimediaImageClient, storageService);
        mockMvc = MockMvcBuilders.standaloneSetup(new WebImageController(service)).build();
    }

    // Une URL sans signature est refusée avant tout appel Wikimedia.
    @Test
    void thumb_rejectsUnsignedUrlWithoutNetwork() throws Exception {
        mockMvc.perform(get("/api/web-images/thumb").param("url", THUMB)).andExpect(status().isForbidden());
        verify(wikimediaImageClient, never()).downloadThumb(THUMB);
    }

    // Une signature altérée est refusée avant tout appel Wikimedia.
    @Test
    void thumb_rejectsTamperedSignatureWithoutNetwork() throws Exception {
        long exp = Instant.now().plusSeconds(600).getEpochSecond();
        String sig = storageService.signWebThumb(THUMB, exp);
        String tampered = sig.substring(0, sig.length() - 1) + (sig.endsWith("a") ? "b" : "a");

        mockMvc.perform(get("/api/web-images/thumb")
                        .param("url", THUMB)
                        .param("exp", String.valueOf(exp))
                        .param("sig", tampered))
                .andExpect(status().isForbidden());
        verify(wikimediaImageClient, never()).downloadThumb(THUMB);
    }

    // Une URL expirée est refusée avant tout appel Wikimedia.
    @Test
    void thumb_rejectsExpiredUrlWithoutNetwork() throws Exception {
        long exp = Instant.now().minusSeconds(30).getEpochSecond();
        String sig = storageService.signWebThumb(THUMB, exp);

        mockMvc.perform(get("/api/web-images/thumb")
                        .param("url", THUMB)
                        .param("exp", String.valueOf(exp))
                        .param("sig", sig))
                .andExpect(status().isForbidden());
        verify(wikimediaImageClient, never()).downloadThumb(THUMB);
    }

    // Une signature média réutilisée n'ouvre pas la vignette.
    @Test
    void thumb_rejectsReusedMediaSignatureWithoutNetwork() throws Exception {
        long exp = Instant.now().plusSeconds(600).getEpochSecond();
        String mediaSig = storageService.sign(THUMB, exp);

        mockMvc.perform(get("/api/web-images/thumb")
                        .param("url", THUMB)
                        .param("exp", String.valueOf(exp))
                        .param("sig", mediaSig))
                .andExpect(status().isForbidden());
        verify(wikimediaImageClient, never()).downloadThumb(THUMB);
    }

    // Une URL valide sert la vignette puis la relit depuis le cache.
    @Test
    void thumb_validUrlIsServedAndCached() throws Exception {
        when(wikimediaImageClient.downloadThumb(THUMB)).thenReturn(new WebImageThumb(JPEG, "image/jpeg"));
        long exp = Instant.now().plusSeconds(600).getEpochSecond();
        String sig = storageService.signWebThumb(THUMB, exp);

        mockMvc.perform(get("/api/web-images/thumb")
                        .param("url", THUMB)
                        .param("exp", String.valueOf(exp))
                        .param("sig", sig))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(content().bytes(JPEG));

        mockMvc.perform(get("/api/web-images/thumb")
                        .param("url", THUMB)
                        .param("exp", String.valueOf(exp))
                        .param("sig", sig))
                .andExpect(status().isOk())
                .andExpect(content().bytes(JPEG));
        verify(wikimediaImageClient, times(1)).downloadThumb(THUMB);
    }

    // Délègue la recherche d'images web au service.
    @Test
    void search_delegatesToService() {
        WebImageSearchService service = org.mockito.Mockito.mock(WebImageSearchService.class);
        WebImageController controller = new WebImageController(service);
        WebImageHit hit = new WebImageHit("File:A.jpg", "A.jpg", "/api/web-images/thumb?url=x", "CC0", "A");
        when(service.search("parc")).thenReturn(List.of(hit));
        assertThat(controller.search("parc")).containsExactly(hit);
    }
}
