package org.sgaa.site;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HealthControllerTest {

    @Test
    void healthReturnsUpAndProfile() {
        var body = new HealthController("dev").health();

        assertThat(body.code()).isZero();
        assertThat(body.data()).containsEntry("status", "UP").containsEntry("profile", "dev");
    }
}
