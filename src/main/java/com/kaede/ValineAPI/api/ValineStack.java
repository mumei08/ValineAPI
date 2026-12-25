package com.kaede.ValineAPI.api;

import java.util.Objects;

/** An exact snapshot of a nonempty liquid or gas stack. */
public record ValineStack<K>(K key, ValineAmount amount) {
    public ValineStack {
        Objects.requireNonNull(key, "key");
        if (Objects.requireNonNull(amount, "amount").isZero()) {
            throw new IllegalArgumentException("Stack amount must be positive");
        }
    }
}
