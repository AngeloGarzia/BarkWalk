package com.barkwalk.dog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.barkwalk.dog.breed.DogApiBreedClient;
import com.barkwalk.dog.breed.DogApiBreedClient.DogApiAttributes;
import com.barkwalk.dog.breed.DogApiBreedClient.DogApiBreed;
import java.util.List;
import org.junit.jupiter.api.Test;

class BreedCatalogServiceTest {

    @Test
    void keepsFciBreedsAndLocalFallbacks() {
        DogApiBreedClient client = mock(DogApiBreedClient.class);
        when(client.listBreeds())
                .thenReturn(List.of(
                        new DogApiBreed(new DogApiAttributes("Beagle", List.of("AKC", "FCI"))),
                        new DogApiBreed(new DogApiAttributes("Alaskan Klee Kai", List.of("UKC"))),
                        new DogApiBreed(new DogApiAttributes("  Affenpinscher  ", List.of("fci")))));

        List<String> names = new BreedCatalogService(client).listBreeds();

        assertThat(names).contains("Beagle", "Affenpinscher", "Croisé / Mixte", "Race inconnue");
        assertThat(names).doesNotContain("Alaskan Klee Kai");
    }

    @Test
    void fallsBackToLocalBreedsWhenRemoteCatalogIsEmpty() {
        DogApiBreedClient client = mock(DogApiBreedClient.class);
        when(client.listBreeds()).thenReturn(List.of());

        assertThat(new BreedCatalogService(client).listBreeds())
                .containsExactly("Croisé / Mixte", "Race inconnue");
    }
}
