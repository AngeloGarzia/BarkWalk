package com.barkwalk.storage.web;

import com.barkwalk.storage.WebImageDtos.WebImageHit;
import com.barkwalk.storage.WebImageSearchService;
import java.util.List;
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
}
