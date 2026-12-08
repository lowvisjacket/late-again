package io.github.lowvisjacket.lateagain.logic.service;

import io.github.lowvisjacket.lateagain.data.repository.RouteDelayRepository;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class DelayStoreTest {

    private final DelayStore store = new DelayStore(mock(RouteDelayRepository.class));

    @Test
    void unknownTripHasNoDelay() {
        assertThat(store.getDelay("nope")).isNull();
        assertThat(store.getDelay(null)).isNull();
    }

    @Test
    void returnsLateEarlyAndOnTimeDelaysAsGiven() {
        store.replaceAll("metro", Map.of("late", 180, "early", -90, "onTime", 0));

        assertThat(store.getDelay("late")).isEqualTo(180);
        assertThat(store.getDelay("early")).isEqualTo(-90);
        assertThat(store.getDelay("onTime")).isZero();   // 0 is a real value, not "missing"
    }

    @Test
    void replaceAllDropsTripsThatAreNoLongerInTheFeed() {
        store.replaceAll("metro", Map.of("a", 60, "b", 120));
        store.replaceAll("metro", Map.of("b", 30));

        assertThat(store.getDelay("a")).isNull();
        assertThat(store.getDelay("b")).isEqualTo(30);
    }

    @Test
    void ignoresNullKeysAndValues() {
        Map<String, Integer> input = new HashMap<>();
        input.put("ok", 10);
        input.put("noDelay", null);
        input.put(null, 5);

        store.replaceAll("metro", input);

        assertThat(store.getDelay("ok")).isEqualTo(10);
        assertThat(store.getDelay("noDelay")).isNull();
    }

    @Test
    void laterChangesToTheCallersMapDoNotLeakIn() {
        Map<String, Integer> input = new HashMap<>(Map.of("a", 10));
        store.replaceAll("metro", input);
        input.put("a", 999);

        assertThat(store.getDelay("a")).isEqualTo(10);
    }
}
