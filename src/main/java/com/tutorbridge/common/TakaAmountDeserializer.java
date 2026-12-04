package com.tutorbridge.common;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import java.io.IOException;
import java.util.Locale;

/**
 * Jackson deserializer accepting integer or formatted Bangladeshi Taka amounts
 * (e.g. 5000, "5,000", "৳5000", "Tk 5,000", "BDT 12,500", "5000/-").
 */
public class TakaAmountDeserializer extends JsonDeserializer<Integer> {

    private static final String ERROR_MESSAGE = "Enter an amount in taka, like 5000.";

    @Override
    public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        JsonToken token = parser.currentToken();
        if (token == JsonToken.VALUE_NULL) {
            return null;
        }
        if (token == JsonToken.VALUE_NUMBER_INT) {
            int value = parser.getIntValue();
            if (value < 0) {
                throw new BadRequestException(ERROR_MESSAGE);
            }
            return value;
        }
        if (token == JsonToken.VALUE_STRING) {
            return parseAmount(parser.getText());
        }
        throw new BadRequestException(ERROR_MESSAGE);
    }

    public static int parseAmount(String raw) {
        if (raw == null) {
            throw new BadRequestException(ERROR_MESSAGE);
        }
        String cleaned = raw.trim();
        if (cleaned.isEmpty()) {
            throw new BadRequestException(ERROR_MESSAGE);
        }

        // Strip common currency prefixes and trailing "/-"
        cleaned = cleaned.replace("৳", "");
        String upper = cleaned.toUpperCase(Locale.ROOT);
        if (upper.startsWith("BDT")) {
            cleaned = cleaned.substring(3);
        } else if (upper.startsWith("TK.")) {
            cleaned = cleaned.substring(3);
        } else if (upper.startsWith("TK")) {
            cleaned = cleaned.substring(2);
        }
        cleaned = cleaned.trim();
        if (cleaned.endsWith("/-")) {
            cleaned = cleaned.substring(0, cleaned.length() - 2).trim();
        }
        cleaned = cleaned.replace(",", "").replace(" ", "");

        if (!cleaned.matches("\\d+")) {
            throw new BadRequestException(ERROR_MESSAGE);
        }
        try {
            return Integer.parseInt(cleaned);
        } catch (NumberFormatException ex) {
            throw new BadRequestException(ERROR_MESSAGE);
        }
    }
}
