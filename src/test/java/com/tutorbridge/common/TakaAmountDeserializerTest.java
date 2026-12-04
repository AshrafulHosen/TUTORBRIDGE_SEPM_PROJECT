package com.tutorbridge.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import org.junit.jupiter.api.Test;

class TakaAmountDeserializerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    record AmountWrapper(@JsonDeserialize(using = TakaAmountDeserializer.class) Integer amount) {
    }

    @Test
    void acceptsIntegersAndFormattedTakaStrings() throws Exception {
        assertThat(objectMapper.readValue("{\"amount\":5000}", AmountWrapper.class).amount()).isEqualTo(5000);
        assertThat(objectMapper.readValue("{\"amount\":\"5,000\"}", AmountWrapper.class).amount()).isEqualTo(5000);
        assertThat(objectMapper.readValue("{\"amount\":\"৳5000\"}", AmountWrapper.class).amount()).isEqualTo(5000);
        assertThat(objectMapper.readValue("{\"amount\":\"Tk 5,000\"}", AmountWrapper.class).amount()).isEqualTo(5000);
        assertThat(objectMapper.readValue("{\"amount\":\"BDT 12,500\"}", AmountWrapper.class).amount()).isEqualTo(12500);
        assertThat(objectMapper.readValue("{\"amount\":\"5000/-\"}", AmountWrapper.class).amount()).isEqualTo(5000);
        assertThat(objectMapper.readValue("{\"amount\":null}", AmountWrapper.class).amount()).isNull();
    }

    @Test
    void rejectsInvalidAmountsWithHelpfulMessage() {
        assertThatThrownBy(() -> objectMapper.readValue("{\"amount\":\"abc\"}", AmountWrapper.class))
                .hasCauseInstanceOf(BadRequestException.class)
                .hasMessageContaining("Enter an amount in taka, like 5000.");
        assertThatThrownBy(() -> objectMapper.readValue("{\"amount\":-500}", AmountWrapper.class))
                .hasCauseInstanceOf(BadRequestException.class)
                .hasMessageContaining("Enter an amount in taka, like 5000.");
        assertThatThrownBy(() -> objectMapper.readValue("{\"amount\":\"\"}", AmountWrapper.class))
                .hasCauseInstanceOf(BadRequestException.class)
                .hasMessageContaining("Enter an amount in taka, like 5000.");
    }
}
