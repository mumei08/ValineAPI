package com.kaede.ValineAPI.api;

import java.math.BigInteger;
import java.util.Optional;

/** Single-resource storage. Access it on the owning game thread. */
public interface BigTankHandler<K> {
    Optional<BigStack<K>> contents();

    /** An empty value means no configured capacity. */
    Optional<BigInteger> capacity();

    /** Returns the accepted amount. A zero request is a no-op. */
    BigInteger insert(K key, BigInteger amount, TransferAction action);

    /** Returns the extracted amount, or zero for a different resource or a zero request. */
    BigInteger extract(K key, BigInteger amount, TransferAction action);

    /** Includes the fractional part when implemented by a fractional tank. */
    default Optional<ValineStack<K>> contentsExact() {
        return contents().map(stack -> new ValineStack<>(stack.key(), ValineAmount.of(stack.amount())));
    }

    default ValineAmount insertExact(K key, ValineAmount amount, TransferAction action) {
        return ValineAmount.of(insert(key, amount.whole(), action));
    }

    default ValineAmount extractExact(K key, ValineAmount amount, TransferAction action) {
        return ValineAmount.of(extract(key, amount.whole(), action));
    }
}
