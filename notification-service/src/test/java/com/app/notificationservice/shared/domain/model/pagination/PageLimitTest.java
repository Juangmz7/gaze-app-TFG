package com.app.notificationservice.shared.domain.model.pagination;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.app.notificationservice.shared.domain.exception.InvalidPageLimitException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageLimitTest {

    @Test
    void shouldDefaultToTwentyWhenTheClientSendsNoLimit() {
        assertThat(PageLimit.parseOptional(null).value()).isEqualTo(PageLimit.DEFAULT).isEqualTo(20);
    }

    @Test
    void shouldAcceptEveryWholeNumberFromOneToFifty() {
        assertThat(PageLimit.parseOptional("1").value()).isEqualTo(1);
        assertThat(PageLimit.parseOptional("50").value()).isEqualTo(PageLimit.MAX);
        assertThat(PageLimit.parseOptional("007").value()).isEqualTo(7);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0", "51", "-1", "+5", "1.5", "abc", " 5", "5 ", "1000", "99999999999"})
    void shouldRejectAnythingElseAsInvalidLimit(String raw) {
        assertThatThrownBy(() -> PageLimit.parseOptional(raw)).isInstanceOf(InvalidPageLimitException.class);
    }

    @Test
    void shouldRejectOutOfRangeValuesOnConstruction() {
        assertThatThrownBy(() -> new PageLimit(0)).isInstanceOf(InvalidPageLimitException.class);
        assertThatThrownBy(() -> new PageLimit(51)).isInstanceOf(InvalidPageLimitException.class);
    }

    @Test
    void shouldReadOneRowMoreThanThePageToKnowWhetherAnotherFollows() {
        assertThat(new PageLimit(20).lookaheadSize()).isEqualTo(21);
    }
}
