package com.pokercafe.tournament;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import com.pokercafe.common.BusinessException;
import org.springframework.stereotype.Component;

@Component
public class TournamentJson {
    private final ObjectMapper strictMapper;
    private final ObjectMapper lenientMapper;

    public TournamentJson(ObjectMapper mapper) {
        this.strictMapper = mapper;
        this.lenientMapper = mapper.rebuild().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false).build();
    }

    public String write(Object value) {
        try {
            return strictMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize JSON payload", ex);
        }
    }

    public <T> T read(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return lenientMapper.readValue(json, type);
        } catch (JacksonException ex) {
            throw new BusinessException("Invalid stored tournament configuration JSON");
        }
    }
}
