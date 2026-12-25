package com.kaede.ValineAPI.api;

import java.math.BigInteger;
import java.util.Optional;

/** Energy in VE. Access it on the owning game thread. */
public interface BigEnergyHandler {
    BigInteger stored();

    /** Capacity rounded down to whole VE. An empty value means no configured capacity. */
    Optional<BigInteger> capacity();

    /** Includes any capacity below one VE. */
    default Optional<ValineAmount> capacityExact() {
        return capacity().map(ValineAmount::of);
    }

    /** Returns the accepted amount. A zero request is a no-op. */
    BigInteger insert(BigInteger amount, TransferAction action);

    /** Returns the extracted amount. A zero request is a no-op. */
    BigInteger extract(BigInteger amount, TransferAction action);

    /** Includes fractional VE when implemented by a fractional storage. */
    default ValineAmount storedExact() {
        return ValineAmount.of(stored());
    }

    /** Implementations with whole-unit storage only consider the whole part. */
    default ValineAmount insertExact(ValineAmount amount, TransferAction action) {
        return ValineAmount.of(insert(amount.whole(), action));
    }

    /** Implementations with whole-unit storage only consider the whole part. */
    default ValineAmount extractExact(ValineAmount amount, TransferAction action) {
        return ValineAmount.of(extract(amount.whole(), action));
    }
}
