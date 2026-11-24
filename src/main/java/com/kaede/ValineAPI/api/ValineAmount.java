package com.kaede.ValineAPI.api;

import java.math.BigInteger;
import java.util.Objects;

/**
 * An exact, non-negative amount of VE, VF, or VG. The remainder is expressed in the
 * corresponding external unit (FE, liquid mB, or gas mB). The fraction preserves
 * sub-FE precision when bridging fixed-point Joules.
 */
public record ValineAmount(BigInteger whole, long legacyRemainder, BigInteger fractionNumerator,
                           BigInteger fractionDenominator) implements Comparable<ValineAmount> {
    public static final long LEGACY_UNITS_PER_UNIT = Long.MAX_VALUE;
    public static final ValineAmount ZERO = new ValineAmount(BigInteger.ZERO, 0);
    public static final ValineAmount ONE = new ValineAmount(BigInteger.ONE, 0);
    private static final BigInteger SCALE = BigInteger.valueOf(LEGACY_UNITS_PER_UNIT);

    public ValineAmount(BigInteger whole, long legacyRemainder) {
        this(whole, legacyRemainder, BigInteger.ZERO, BigInteger.ONE);
    }

    public ValineAmount {
        Objects.requireNonNull(whole, "whole");
        Objects.requireNonNull(fractionNumerator, "fractionNumerator");
        Objects.requireNonNull(fractionDenominator, "fractionDenominator");
        if (whole.signum() < 0 || legacyRemainder < 0 || legacyRemainder >= LEGACY_UNITS_PER_UNIT
              || fractionNumerator.signum() < 0 || fractionNumerator.compareTo(fractionDenominator) >= 0) {
            throw new IllegalArgumentException("Invalid Valine amount");
        }
        if (!fractionDenominator.equals(BigInteger.ONE)) {
            BigInteger factor = fractionNumerator.gcd(fractionDenominator);
            fractionNumerator = fractionNumerator.divide(factor);
            fractionDenominator = fractionDenominator.divide(factor);
        }
    }

    public static ValineAmount of(BigInteger whole) {
        return new ValineAmount(whole, 0);
    }

    public static ValineAmount fromLegacy(long amount) {
        return amount == LEGACY_UNITS_PER_UNIT ? ONE : new ValineAmount(BigInteger.ZERO, amount);
    }

    public static ValineAmount fromLegacy(BigInteger amount) {
        BigInteger[] parts = Objects.requireNonNull(amount, "amount").divideAndRemainder(SCALE);
        return new ValineAmount(parts[0], parts[1].longValueExact());
    }

    /** Constructs an amount from a rational number of external units. */
    public static ValineAmount fromLegacyRatio(BigInteger numerator, BigInteger denominator) {
        if (numerator.signum() < 0 || denominator.signum() <= 0) {
            throw new IllegalArgumentException("Invalid legacy ratio");
        }
        BigInteger[] external = numerator.divideAndRemainder(denominator);
        BigInteger[] parts = external[0].divideAndRemainder(SCALE);
        return new ValineAmount(parts[0], parts[1].longValueExact(), external[1], denominator);
    }

    /** Returns external units multiplied by a nonnegative factor and rounded down. */
    public BigInteger scaledLegacyFloor(BigInteger multiplier) {
        int sign = multiplier.signum();
        if (sign < 0) {
            throw new IllegalArgumentException("Negative scale");
        }
        if (sign == 0) {
            return BigInteger.ZERO;
        }
        BigInteger external = whole.multiply(SCALE).add(BigInteger.valueOf(legacyRemainder));
        return external.multiply(multiplier).add(fractionNumerator.multiply(multiplier).divide(fractionDenominator));
    }

    /** Converts to external units, clamping to the maximum value of a signed long. */
    public long legacyLong() {
        return whole.signum() == 0 ? legacyRemainder : LEGACY_UNITS_PER_UNIT;
    }

    /** Converts to external units, clamping to the maximum value of a signed int. */
    public int legacyInt() {
        return (int) Math.min(legacyLong(), Integer.MAX_VALUE);
    }

    public boolean isZero() {
        return whole.signum() == 0 && legacyRemainder == 0 && fractionNumerator.signum() == 0;
    }

    public ValineAmount add(ValineAmount other) {
        BigInteger total = whole.add(other.whole);
        long untilCarry = LEGACY_UNITS_PER_UNIT - other.legacyRemainder;
        long remainder;
        if (legacyRemainder >= untilCarry) {
            total = total.add(BigInteger.ONE);
            remainder = legacyRemainder - untilCarry;
        } else {
            remainder = legacyRemainder + other.legacyRemainder;
        }
        if (fractionNumerator.signum() == 0 && other.fractionNumerator.signum() == 0) {
            return new ValineAmount(total, remainder);
        }
        BigInteger denominator = fractionDenominator.multiply(other.fractionDenominator);
        BigInteger numerator = fractionNumerator.multiply(other.fractionDenominator)
              .add(other.fractionNumerator.multiply(fractionDenominator));
        if (numerator.compareTo(denominator) >= 0) {
            numerator = numerator.subtract(denominator);
            if (++remainder == LEGACY_UNITS_PER_UNIT) {
                total = total.add(BigInteger.ONE);
                remainder = 0;
            }
        }
        return new ValineAmount(total, remainder, numerator, denominator);
    }

    public ValineAmount subtract(ValineAmount other) {
        BigInteger remaining = whole.subtract(other.whole);
        long remainder = legacyRemainder - other.legacyRemainder;
        BigInteger denominator = fractionDenominator.multiply(other.fractionDenominator);
        BigInteger numerator = fractionNumerator.multiply(other.fractionDenominator)
              .subtract(other.fractionNumerator.multiply(fractionDenominator));
        if (numerator.signum() < 0) {
            numerator = numerator.add(denominator);
            remainder--;
        }
        if (remainder < 0) {
            remaining = remaining.subtract(BigInteger.ONE);
            remainder += LEGACY_UNITS_PER_UNIT;
        }
        return new ValineAmount(remaining, remainder, numerator, denominator);
    }

    public ValineAmount min(ValineAmount other) {
        return compareTo(other) <= 0 ? this : other;
    }

    @Override
    public int compareTo(ValineAmount other) {
        int units = whole.compareTo(other.whole);
        if (units != 0) {
            return units;
        }
        int legacy = Long.compare(legacyRemainder, other.legacyRemainder);
        if (legacy != 0) {
            return legacy;
        }
        if (fractionDenominator.equals(other.fractionDenominator)) {
            return fractionNumerator.compareTo(other.fractionNumerator);
        }
        return fractionNumerator.multiply(other.fractionDenominator)
              .compareTo(other.fractionNumerator.multiply(fractionDenominator));
    }
}
