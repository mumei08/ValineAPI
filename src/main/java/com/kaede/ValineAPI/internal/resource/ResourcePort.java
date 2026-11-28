package com.kaede.ValineAPI.internal.resource;

import com.kaede.ValineAPI.api.BigEnergyHandler;
import com.kaede.ValineAPI.api.BigTankHandler;
import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineStack;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Supplier;

/** Common transfer operations for Valine, Forge, and Mekanism endpoints. */
public record ResourcePort<K>(Supplier<List<ValineStack<K>>> reader, Transfer<K> insertion, Transfer<K> extraction) {
    public enum Energy { VE }

    @FunctionalInterface
    public interface Transfer<K> {
        ValineAmount move(K key, ValineAmount amount, TransferAction action);
    }

    public List<ValineStack<K>> contents() {
        return reader.get();
    }

    public ValineAmount insert(K key, ValineAmount amount, TransferAction action) {
        return insertion.move(key, amount, action);
    }

    public ValineAmount extract(K key, ValineAmount amount, TransferAction action) {
        return extraction.move(key, amount, action);
    }

    public static <K> ResourcePort<K> tank(BigTankHandler<K> tank) {
        return new ResourcePort<>(() -> tank.contentsExact().stream().toList(), tank::insertExact, tank::extractExact);
    }

    public static ResourcePort<Energy> energy(BigEnergyHandler energy) {
        return new ResourcePort<>(() -> single(Energy.VE, energy.storedExact()),
              (key, amount, action) -> energy.insertExact(amount, action),
              (key, amount, action) -> energy.extractExact(amount, action));
    }

    public static <K> List<ValineStack<K>> single(K key, ValineAmount amount) {
        return amount.isZero() ? List.of() : List.of(new ValineStack<>(key, amount));
    }

    public static <K> List<ValineStack<K>> aggregate(List<ValineStack<K>> stacks) {
        var totals = new LinkedHashMap<K, ValineAmount>();
        for (ValineStack<K> stack : stacks) {
            totals.merge(stack.key(), stack.amount(), ValineAmount::add);
        }
        return totals.entrySet().stream().map(entry -> new ValineStack<>(entry.getKey(), entry.getValue())).toList();
    }
}
