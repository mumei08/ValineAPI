package com.kaede.ValineAPI.api;

import java.math.BigInteger;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

final class Amounts {
    private static final String LEGACY = "amount";
    private static final String WHOLE = "whole";
    private static final String REMAINDER = "remainder";
    private static final String FRACTION_NUMERATOR = "fraction_numerator";
    private static final String FRACTION_DENOMINATOR = "fraction_denominator";

    private Amounts() {}

    static BigInteger nonNegative(BigInteger value) {
        if (Objects.requireNonNull(value, "amount").signum() < 0) {
            throw new IllegalArgumentException("Amount must be non-negative");
        }
        return value;
    }

    static Optional<BigInteger> validateCapacity(Optional<BigInteger> capacity) {
        return capacity.map(Amounts::nonNegative);
    }

    static ValineAmount accepted(Optional<BigInteger> capacity, ValineAmount stored, ValineAmount requested) {
        return acceptedExact(capacity.map(ValineAmount::of), stored, requested);
    }

    static ValineAmount acceptedExact(Optional<ValineAmount> capacity, ValineAmount stored, ValineAmount requested) {
        return capacity.isPresent() ? requested.min(capacity.get().subtract(stored)) : requested;
    }

    static ValineAmount read(CompoundTag data, Optional<BigInteger> capacity) {
        return readExact(data, capacity.map(ValineAmount::of));
    }

    static ValineAmount readExact(CompoundTag data, Optional<ValineAmount> capacity) {
        ValineAmount amount;
        boolean fraction = data.contains(FRACTION_NUMERATOR) || data.contains(FRACTION_DENOMINATOR);
        if (data.contains(LEGACY)) {
            if (data.contains(WHOLE) || data.contains(REMAINDER) || fraction) {
                throw new IllegalArgumentException("Saved amount has mixed formats");
            }
            amount = ValineAmount.fromLegacy(readPositive(data, LEGACY));
        } else {
            BigInteger whole = data.contains(WHOLE) ? readPositive(data, WHOLE) : BigInteger.ZERO;
            if (data.contains(REMAINDER) && !data.contains(REMAINDER, Tag.TAG_LONG)) {
                throw new IllegalArgumentException("Saved remainder must be an NBT long");
            }
            amount = fraction
                  ? new ValineAmount(whole, data.getLong(REMAINDER), readPositive(data, FRACTION_NUMERATOR),
                        readPositive(data, FRACTION_DENOMINATOR))
                  : new ValineAmount(whole, data.getLong(REMAINDER));
        }
        if (capacity.isPresent() && amount.compareTo(capacity.get()) > 0) {
            throw new IllegalArgumentException("Saved amount is outside storage capacity");
        }
        return amount;
    }

    private static BigInteger readPositive(CompoundTag data, String key) {
        if (!data.contains(key, Tag.TAG_BYTE_ARRAY)) {
            throw new IllegalArgumentException("Saved amount must be an NBT byte array");
        }
        byte[] bytes = data.getByteArray(key);
        if (bytes.length == 0) {
            throw new IllegalArgumentException("Saved amount is missing its bytes");
        }
        BigInteger amount = new BigInteger(bytes);
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Saved amount must be positive");
        }
        return amount;
    }

    static void write(CompoundTag data, ValineAmount amount) {
        if (amount.whole().signum() > 0) {
            data.putByteArray(WHOLE, amount.whole().toByteArray());
        }
        if (amount.legacyRemainder() != 0) {
            data.putLong(REMAINDER, amount.legacyRemainder());
        }
        if (amount.fractionNumerator().signum() != 0) {
            data.putByteArray(FRACTION_NUMERATOR, amount.fractionNumerator().toByteArray());
            data.putByteArray(FRACTION_DENOMINATOR, amount.fractionDenominator().toByteArray());
        }
    }
}
