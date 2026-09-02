package com.example.fitlink.common.web;

import com.example.fitlink.common.exception.BadRequestException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The window over a list endpoint, and the property that makes it worth having.
 *
 * <p>HANDOFF §0.2a 11. The trap in "add pagination" is adding it as an opt-in:
 * every existing caller keeps sending no parameters, keeps getting everything,
 * and the endpoint is exactly as unbounded as it was — but the ticket is closed.
 * The one test here that really matters is
 * {@link #boundApppliesWithoutTheCallerAskingForIt}.
 */
class PageParamsTest {

    @Test
    @DisplayName("THE POINT: a caller that asks for nothing is still bounded")
    void boundApppliesWithoutTheCallerAskingForIt() {
        PageParams params = PageParams.of(null, null);

        assertThat(params.size())
                .as("opt-in pagination bounds nothing; this is why the default is a real limit")
                .isEqualTo(PageParams.DEFAULT_SIZE);
        assertThat(params.page()).isZero();
        assertThat(params.toPageable().getPageSize()).isEqualTo(PageParams.DEFAULT_SIZE);
    }

    @Test
    @DisplayName("a caller asking for more than the maximum is told, not quietly trimmed")
    void oversizedRequestIsRefused() {
        assertThatThrownBy(() -> PageParams.of(0, PageParams.MAX_SIZE + 1))
                .as("silently substituting a default hides the caller's mistake from them")
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining(String.valueOf(PageParams.MAX_SIZE));
    }

    @Test
    @DisplayName("nonsense is refused rather than coerced")
    void nonsenseIsRefused() {
        assertThatThrownBy(() -> PageParams.of(-1, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> PageParams.of(0, 0)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> PageParams.of(0, -5)).isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("an explicit window is honoured exactly")
    void explicitWindowIsHonoured() {
        PageParams params = PageParams.of(3, 25);

        assertThat(params.toPageable().getPageNumber()).isEqualTo(3);
        assertThat(params.toPageable().getPageSize()).isEqualTo(25);
        assertThat(params.toPageable().getOffset())
                .as("page 3 of 25 starts at row 75")
                .isEqualTo(75);
    }

    @Test
    @DisplayName("the maximum itself is allowed — the bound is inclusive")
    void maximumIsAllowed() {
        assertThat(PageParams.of(0, PageParams.MAX_SIZE).size()).isEqualTo(PageParams.MAX_SIZE);
    }
}
