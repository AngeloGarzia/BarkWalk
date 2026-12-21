package com.barkwalk.dog.breed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class DogApiBreedClientTest {

    private DogApiBreedClient client;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://dogapi.dog");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new DogApiBreedClient(builder.build());
    }

    @Test
    void readsBreedNamesAndRecognizedClubs() {
        server.expect(requestTo("https://dogapi.dog/api/v2/breeds?page%5Bsize%5D=1000"))
                .andRespond(withSuccess(
                        """
                        {"data":[{"attributes":{"name":"Beagle","recognized_by":["AKC","FCI"]}}]}
                        """,
                        MediaType.APPLICATION_JSON));

        var breeds = client.listBreeds();

        assertThat(breeds).hasSize(1);
        assertThat(breeds.getFirst().attributes().name()).isEqualTo("Beagle");
        assertThat(breeds.getFirst().attributes().recognizedBy()).contains("FCI");
        server.verify();
    }
}
