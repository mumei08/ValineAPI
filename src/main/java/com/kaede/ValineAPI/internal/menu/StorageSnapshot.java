package com.kaede.ValineAPI.internal.menu;

import com.kaede.ValineAPI.api.FluidKey;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineStack;
import com.kaede.ValineAPI.internal.storage.StorageUnit;
import java.math.BigInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Small UI representation. Never sends arbitrary-size storage NBT over the network. */
public record StorageSnapshot(String resource, String whole, int wholeBits, long remainder, String fraction,
                       int gaugeLevel, int scaleExponent, boolean externalScale) {
    public static final int GAUGE_STEPS = 64;
    public static final StorageSnapshot EMPTY = new StorageSnapshot("", "0", 0, 0, "", 0, 0, false);

    static StorageSnapshot capture(ValineStack<?> stack) {
        ValineAmount amount = stack.amount();
        int bits = amount.whole().bitLength();
        String whole = bits <= 128 ? amount.whole().toString() : "";
        String fraction = "";
        if (amount.fractionNumerator().signum() != 0) {
            fraction = amount.fractionDenominator().bitLength() <= 64
                  ? amount.fractionNumerator() + "/" + amount.fractionDenominator() : "~";
        }
        BigInteger integer = bits > 0 ? amount.whole() : BigInteger.valueOf(amount.legacyRemainder());
        int exponent = integer.bitLength();
        int filled;
        if (exponent == 0) {
            filled = amount.fractionNumerator().shiftLeft(6).divide(amount.fractionDenominator()).intValueExact();
        } else {
            filled = integer.shiftRight(exponent - 6).intValueExact();
        }
        Object key = stack.key();
        String id = key instanceof FluidKey fluid ? fluid.id().toString()
              : key instanceof ResourceLocation gas ? gas.toString() : "";
        return new StorageSnapshot(id.length() > 128 ? id.substring(0, 127) + "…" : id, whole, bits,
              amount.legacyRemainder(), fraction, Math.max(1, filled), exponent, bits == 0);
    }

    public Component quantity(StorageUnit unit) {
        Component value = whole.isEmpty() ? Component.translatable("menu.valineapi.storage.range", wholeBits - 1, wholeBits)
              : Component.literal(whole);
        return Component.translatable("menu.valineapi.storage.quantity", value, unit.name());
    }

    public Component remainderText(StorageUnit unit) {
        if (fraction.isEmpty()) {
            return Component.translatable("menu.valineapi.storage.remainder", Long.toString(remainder), unit.externalUnit());
        }
        if (fraction.equals("~")) {
            return Component.translatable("menu.valineapi.storage.tiny_fraction", Long.toString(remainder), unit.externalUnit());
        }
        if (remainder == 0) {
            return Component.translatable("menu.valineapi.storage.remainder", fraction, unit.externalUnit());
        }
        return Component.translatable("menu.valineapi.storage.fraction", Long.toString(remainder), fraction, unit.externalUnit());
    }

    public Component scaleText(StorageUnit unit) {
        String symbol = externalScale ? unit.externalUnit() : unit.name();
        return scaleExponent == 0 ? Component.translatable("menu.valineapi.storage.scale_one", symbol)
              : Component.translatable("menu.valineapi.storage.scale_power", scaleExponent, symbol);
    }

    public CompoundTag toTag() {
        var tag = new CompoundTag();
        tag.putString("Resource", resource);
        tag.putString("Whole", whole);
        tag.putInt("WholeBits", wholeBits);
        tag.putLong("Remainder", remainder);
        tag.putString("Fraction", fraction);
        tag.putInt("Gauge", gaugeLevel);
        tag.putInt("Exponent", scaleExponent);
        tag.putBoolean("ExternalScale", externalScale);
        return tag;
    }

    public static StorageSnapshot fromTag(CompoundTag tag) {
        return new StorageSnapshot(tag.getString("Resource"), tag.getString("Whole"), tag.getInt("WholeBits"),
              tag.getLong("Remainder"), tag.getString("Fraction"), tag.getInt("Gauge"),
              tag.getInt("Exponent"), tag.getBoolean("ExternalScale"));
    }

    void write(FriendlyByteBuf buffer) {
        buffer.writeUtf(resource, 128);
        buffer.writeUtf(whole, 40);
        buffer.writeVarInt(wholeBits);
        buffer.writeVarLong(remainder);
        buffer.writeUtf(fraction, 44);
        buffer.writeByte(gaugeLevel);
        buffer.writeVarInt(scaleExponent);
        buffer.writeBoolean(externalScale);
    }

    static StorageSnapshot read(FriendlyByteBuf buffer) {
        return new StorageSnapshot(buffer.readUtf(128), buffer.readUtf(40), buffer.readVarInt(), buffer.readVarLong(),
              buffer.readUtf(44), buffer.readUnsignedByte(), buffer.readVarInt(), buffer.readBoolean());
    }
}
