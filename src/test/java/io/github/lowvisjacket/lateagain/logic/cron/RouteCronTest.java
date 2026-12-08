package io.github.lowvisjacket.lateagain.logic.cron;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Direction names for agencies without NexTrip are made from stop names, which are often in capitals. */
class RouteCronTest {

    @Test
    void tidiesAllCapsStopNamesButKeepsCompassPoints() {
        assertThat(RouteCron.tidy("3RD AVE SE AND 6 1/2 ST SE")).isEqualTo("3rd Ave SE and 6 1/2 St SE");
        assertThat(RouteCron.tidy("48 ST NW AND WEST OF W FR RD")).isEqualTo("48 St NW and West of W Fr Rd");
    }

    @Test
    void leavesMixedCaseNamesAsTheyAre() {
        assertThat(RouteCron.tidy(" Downtown Transit Center ")).isEqualTo("Downtown Transit Center");
    }
}
