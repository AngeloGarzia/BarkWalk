package com.barkwalk.dog.web;

import com.barkwalk.dog.service.BreedCatalogService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Catalogue des races pour le formulaire chien.
@RestController
@RequestMapping("/api/breeds")
public class BreedController {
    private final BreedCatalogService breedCatalogService;

    public BreedController(BreedCatalogService breedCatalogService) {
        this.breedCatalogService = breedCatalogService;
    }

    @GetMapping
    public List<String> list() {
        return breedCatalogService.listBreeds();
    }
}
