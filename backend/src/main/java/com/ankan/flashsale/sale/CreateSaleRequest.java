package com.ankan.flashsale.sale;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.util.UUID;

/** {@code startsAt} may be in the past, which opens the sale immediately. */
public record CreateSaleRequest(
        @NotNull UUID productId,
        @NotNull @Positive Integer totalStock,
        @NotNull @Positive Integer perUserLimit,
        @NotNull Instant startsAt,
        @NotNull @Future Instant endsAt) {

    @AssertTrue(message = "endsAt must be after startsAt")
    @Schema(hidden = true)
    public boolean isWindowValid() {
        // A missing date is already reported by @NotNull.
        return startsAt == null || endsAt == null || endsAt.isAfter(startsAt);
    }
}
