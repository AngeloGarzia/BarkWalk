package com.barkwalk.storage.web;

import com.barkwalk.storage.WebImageDtos.WebImageHit;
import com.barkwalk.storage.WebImageDtos.WebImageThumb;
import com.barkwalk.storage.WebImageSearchService;
import java.time.Duration;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Recherche d'images libres pour les photos d'accroche (utilisateur authentifié).
@RestController
@RequestMapping("/api/web-images")
public class WebImageController {
    private final WebImageSearchService webImageSearchService;

    public WebImageController(WebImageSearchService webImageSearchService) {
        this.webImageSearchService = webImageSearchService;
    }

    @GetMapping
    public List<WebImageHit> search(@RequestParam String q) {
        return webImageSearchService.search(q);
    }

    // Vignette servie par l'application : les balises img n'envoient pas le jeton JWT.
    // L'URL doit être celle émise par la recherche authentifiée (exp + sig).
    @GetMapping("/thumb")
    public ResponseEntity<byte[]> thumb(
            @RequestParam(required = false) String url,
            @RequestParam(required = false) Long exp,
            @RequestParam(required = false) String sig) {
        WebImageThumb image = webImageSearchService.thumb(url, exp, sig);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofHours(6)).cachePublic())
                .body(image.bytes());
    }
}
