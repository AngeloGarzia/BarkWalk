package com.barkwalk.dog.service;

import com.barkwalk.dog.breed.DogApiBreedClient;
import com.barkwalk.dog.breed.DogApiBreedClient.DogApiBreed;
import java.text.Collator;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;

// Catalogue des races officielles FCI, avec repli local si l’API distante est indisponible.
@Service
public class BreedCatalogService {
    static final List<String> EXTRA_BREEDS = List.of("Croisé / Mixte", "Race inconnue");
    private static final Duration CACHE_TTL = Duration.ofHours(24);

    private final DogApiBreedClient dogApiBreedClient;
    private volatile List<String> cached = List.of();
    private volatile Instant cachedAt = Instant.EPOCH;

    public BreedCatalogService(DogApiBreedClient dogApiBreedClient) {
        this.dogApiBreedClient = dogApiBreedClient;
    }

    public List<String> listBreeds() {
        Instant now = Instant.now();
        List<String> snapshot = cached;
        if (!snapshot.isEmpty() && cachedAt.plus(CACHE_TTL).isAfter(now)) {
            return snapshot;
        }
        List<String> loaded = loadBreeds();
        if (loaded.size() > EXTRA_BREEDS.size()) {
            cached = loaded;
            cachedAt = now;
        }
        return loaded;
    }

    private List<String> loadBreeds() {
        Set<String> names = new LinkedHashSet<>(EXTRA_BREEDS);
        for (DogApiBreed breed : dogApiBreedClient.listBreeds()) {
            if (breed == null || breed.attributes() == null) {
                continue;
            }
            String name = breed.attributes().name();
            if (name == null || name.isBlank() || !recognizedByFci(breed.attributes().recognizedBy())) {
                continue;
            }
            names.add(name.trim());
        }
        List<String> sorted = new ArrayList<>(names);
        Collator collator = Collator.getInstance(Locale.FRENCH);
        collator.setStrength(Collator.PRIMARY);
        sorted.sort(collator);
        return List.copyOf(sorted);
    }

    private static boolean recognizedByFci(List<String> recognizedBy) {
        if (recognizedBy == null) {
            return false;
        }
        return recognizedBy.stream().anyMatch(club -> club != null && "FCI".equalsIgnoreCase(club.trim()));
    }
}
