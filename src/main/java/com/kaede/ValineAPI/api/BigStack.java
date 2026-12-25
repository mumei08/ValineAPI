package com.kaede.ValineAPI.api;

import java.math.BigInteger;
import java.util.Objects;

/** A snapshot of one or more whole VF or VG with an immutable resource key. */
public record BigStack<K>(K key, BigInteger amount) {
    public BigStack {
        Objects.requireNonNull(key, "key");
        if (Objects.requireNonNull(amount, "amount").signum() <= 0) {
            throw new IllegalArgumentException("Stack amount must be positive");
        }
    }
}
