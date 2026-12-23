package com.barkwalk.storage.web;

import com.barkwalk.storage.StorageService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Lecture des fichiers média locaux via URL signée (HMAC + expiration).
@RestController
@RequestMapping("/api/media")
public class MediaController {
    private final StorageService storageService;

    public MediaController(StorageService storageService) {
        this.storageService = storageService;
    }

    @GetMapping("/{folder}/{filename:.+}")
    public ResponseEntity<byte[]> oneLevel(
            @PathVariable String folder,
            @PathVariable String filename,
            @RequestParam(required = false) Long exp,
            @RequestParam(required = false) String sig,
            @RequestParam(required = false) Integer w) {
        return serve(folder + "/" + filename, exp, sig, w);
    }

    @GetMapping("/{folder}/{sub}/{filename:.+}")
    public ResponseEntity<byte[]> twoLevels(
            @PathVariable String folder,
            @PathVariable String sub,
            @PathVariable String filename,
            @RequestParam(required = false) Long exp,
            @RequestParam(required = false) String sig,
            @RequestParam(required = false) Integer w) {
        return serve(folder + "/" + sub + "/" + filename, exp, sig, w);
    }

    @GetMapping("/{folder}/{sub}/{nested}/{filename:.+}")
    public ResponseEntity<byte[]> threeLevels(
            @PathVariable String folder,
            @PathVariable String sub,
            @PathVariable String nested,
            @PathVariable String filename,
            @RequestParam(required = false) Long exp,
            @RequestParam(required = false) String sig,
            @RequestParam(required = false) Integer w) {
        return serve(folder + "/" + sub + "/" + nested + "/" + filename, exp, sig, w);
    }

    private ResponseEntity<byte[]> serve(String key, Long exp, String sig, Integer width) {
        storageService.assertValidMediaSignature(key, exp, sig);
        StorageService.ServedMedia media = storageService.loadMedia(key, width);
        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=600")
                .contentType(MediaType.parseMediaType(media.contentType()));
        if ("application/pdf".equals(media.contentType())) {
            response.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"justificatif.pdf\"")
                    .header("X-Content-Type-Options", "nosniff");
        }
        return response.body(media.bytes());
    }
}
