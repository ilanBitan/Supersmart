package com.supersmart.scango.cart.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ScanItemRequest(
        @NotBlank(message = "barcode is required")
        @Pattern(regexp = "\\d{8,14}", message = "barcode must be 8-14 digits")
        String barcode) {
}
