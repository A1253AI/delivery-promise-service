package com.supermart.delivery.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supermart.delivery.events.RecentEventsStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Full app with the embedded KRaft broker on a random port. 15:00Z = 09:00 CT / 10:00 ET on Thu 2026-12-10. */
@SpringBootTest(properties = "delivery.kafka.embedded.port=0")
@AutoConfigureMockMvc
class DeliveryOptionsApiTest {

    private static final String THU_MORNING = "2026-12-10T15:00:00Z";
    private static final String THU_1PM_CT = "2026-12-10T19:00:00Z";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired RecentEventsStore events;

    @Test
    void groceryInDallasGetsSameDayAndStandard() throws Exception {
        mvc.perform(get("/v1/delivery-options")
                        .param("itemId", "I-300").param("sellerId", "SUPERMART").param("zip", "75201")
                        .param("asOf", THU_MORNING))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.options[0].serviceLevel").value("SAME_DAY"))
                .andExpect(jsonPath("$.options[0].deliverBy").value("2026-12-10"))
                .andExpect(jsonPath("$.options[0].fcId").value("DFW1"))
                .andExpect(jsonPath("$.options[0].orderWithinMinutes").value(180))
                .andExpect(jsonPath("$.options[1].serviceLevel").value("STANDARD"))
                .andExpect(jsonPath("$.options[1].deliverBy").value("2026-12-12"))
                .andExpect(jsonPath("$.options[1].carrierId").value("PARCELX"));
    }

    @Test
    void sameDayDisappearsAfterCutoff() throws Exception {
        mvc.perform(get("/v1/delivery-options")
                        .param("itemId", "I-300").param("sellerId", "SUPERMART").param("zip", "75201")
                        .param("asOf", THU_1PM_CT))
                .andExpect(jsonPath("$.options.length()").value(1))
                .andExpect(jsonPath("$.options[0].serviceLevel").value("STANDARD"))
                .andExpect(jsonPath("$.unavailable[0].reason").value("PAST_SAME_DAY_CUTOFF"));
    }

    @Test
    void oversizedItemIsStandardOnly() throws Exception {
        mvc.perform(get("/v1/delivery-options")
                        .param("itemId", "I-100").param("sellerId", "SUPERMART").param("zip", "75201")
                        .param("asOf", THU_MORNING))
                .andExpect(jsonPath("$.unavailable[0].serviceLevel").value("SAME_DAY"))
                .andExpect(jsonPath("$.unavailable[0].reason").value("NOT_ELIGIBLE_FOR_ITEM"))
                .andExpect(jsonPath("$.options[0].serviceLevel").value("STANDARD"));
    }

    @Test
    void restrictedStateIsIneligible() throws Exception {
        mvc.perform(get("/v1/delivery-options")
                        .param("itemId", "I-500").param("sellerId", "SUPERMART").param("zip", "90012"))
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.eligibilityNotes[0]").value("RESTRICTED_IN_STATE:CA"))
                .andExpect(jsonPath("$.options").isEmpty());
    }

    @Test
    void marketplaceSellerOutOfStockNearbyShipsFromFarFc() throws Exception {
        mvc.perform(get("/v1/delivery-options")
                        .param("itemId", "I-200").param("sellerId", "S-1001").param("zip", "10001")
                        .param("asOf", THU_MORNING))
                .andExpect(jsonPath("$.unavailable[0].reason").value("NO_INVENTORY_WITHIN_SAME_DAY_RADIUS"))
                .andExpect(jsonPath("$.options[0].fcId").value("DFW1"))
                .andExpect(jsonPath("$.options[0].deliverBy").value("2026-12-14"));
    }

    @Test
    void remoteZipHasNoCarrierCoverage() throws Exception {
        mvc.perform(get("/v1/delivery-options")
                        .param("itemId", "I-300").param("sellerId", "SUPERMART").param("zip", "59001"))
                .andExpect(jsonPath("$.options").isEmpty())
                .andExpect(jsonPath("$.unavailable[1].reason").value("NO_CARRIER_COVERAGE"));
    }

    @Test
    void unknownZipIsBadRequest() throws Exception {
        mvc.perform(get("/v1/delivery-options")
                        .param("itemId", "I-300").param("sellerId", "SUPERMART").param("zip", "99999"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void malformedZipIsBadRequest() throws Exception {
        mvc.perform(get("/v1/delivery-options")
                        .param("itemId", "I-300").param("sellerId", "SUPERMART").param("zip", "ABC"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void searchImpressionPublishesOneEventPerItemToKafka() throws Exception {
        String body = """
                {"source": "GOOGLE_SEARCH", "query": "wireless headphones", "sessionId": "sess-1", "zip": "75201",
                 "asOf": "%s",
                 "items": [{"itemId": "I-200", "sellerId": "SUPERMART"},
                           {"itemId": "I-200", "sellerId": "S-1001"}]}
                """.formatted(THU_MORNING);
        String response = mvc.perform(post("/v1/search-impressions").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        String impressionId = mapper.readTree(response).path("impressionId").asText();

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            var matching = events.recent(200).stream()
                    .filter(e -> impressionId.equals(e.path("impressionId").asText()))
                    .toList();
            assertThat(matching).hasSize(2);
            JsonNode first = matching.get(0);
            assertThat(first.path("source").asText()).isEqualTo("GOOGLE_SEARCH");
            assertThat(first.path("query").asText()).isEqualTo("wireless headphones");
            assertThat(first.path("customerZip").asText()).isEqualTo("75201");
        });
    }
}
