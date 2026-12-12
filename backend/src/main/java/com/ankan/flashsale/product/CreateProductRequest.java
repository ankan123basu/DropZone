package com.ankan.flashsale.product;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

/** {@code pricePaise} is a boxed type so that a missing price is reported as missing, not as 0. */
public record CreateProductRequest(
        @NotBlank @Size(max = 200) String name,
        @Size(max = 5000) String description,
        @URL(regexp = "^https?://.*", message = "must be an http or https URL") @Size(max = 2048) String imageUrl,
        @NotNull @Positive Long pricePaise) {
}
