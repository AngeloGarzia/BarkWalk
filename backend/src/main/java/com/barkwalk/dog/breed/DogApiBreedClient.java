package com.barkwalk.dog.breed;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

// Client Dog API (https://dogapi.dog) — races reconnues par les clubs officiels, dont la FCI.
@Component
public class DogApiBreedClient {
    private static final Logger log = LoggerFactory.getLogger(DogApiBreedClient.class);
    private static final String BASE = "https://dogapi.dog";

    private final RestClient restClient;

    @Autowired
    public DogApiBreedClient(RestClient.Builder restClientBuilder) {
        this.restClient = restClientBuilder.baseUrl(BASE).build();
    }

    DogApiBreedClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public List<DogApiBreed> listBreeds() {
        try {
            String uri = UriComponentsBuilder.fromPath("/api/v2/breeds")
                    .queryParam("page[size]", 1000)
                    .build()
                    .toUriString();
            DogApiResponse body = restClient.get().uri(uri).retrieve().body(DogApiResponse.class);
            if (body == null || body.data() == null) {
                return List.of();
            }
            return body.data();
        } catch (RestClientException ex) {
            log.warn("dogapi.dog unavailable: {}", sanitizeLog(ex.getMessage()));
            return List.of();
        }
    }

    private static String sanitizeLog(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\r', '_').replace('\n', '_');
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DogApiResponse(List<DogApiBreed> data) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DogApiBreed(DogApiAttributes attributes) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DogApiAttributes(String name, @JsonProperty("recognized_by") List<String> recognizedBy) {}
}
