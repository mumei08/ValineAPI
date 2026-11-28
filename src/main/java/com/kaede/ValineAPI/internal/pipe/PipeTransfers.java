package com.kaede.ValineAPI.internal.pipe;


import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineStack;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import static com.kaede.ValineAPI.api.TransferAction.EXECUTE;
import static com.kaede.ValineAPI.api.TransferAction.SIMULATE;

final class PipeTransfers {
    private PipeTransfers() {}

    record Endpoint<K>(BlockPos pos, ResourcePort<K> port, boolean battery) {
        boolean acceptsFrom(@Nullable BlockPos origin, boolean automaticBatteryOutput) {
            // An explicit pull can charge another battery. Automatic output only powers other equipment.
            return !pos.equals(origin) && !(battery && automaticBatteryOutput);
        }
    }

    static <K> ValineAmount plan(Endpoint<K> source, ValineStack<K> stack, ValineAmount buffered,
          List<Endpoint<K>> sinks, boolean automaticBatteryOutput) {
        ValineAmount limit = buffered.isZero() ? stack.amount() : stack.amount().min(ValineAmount.ONE.subtract(buffered));
        ValineAmount offered = source.port().extract(stack.key(), limit, SIMULATE);
        if (offered.isZero()) {
            return ValineAmount.ZERO;
        }
        ValineAmount total = buffered.add(offered);
        ValineAmount remaining = total;
        for (Endpoint<K> sink : sinks) {
            if (remaining.isZero()) {
                break;
            }
            if (sink.acceptsFrom(source.pos(), automaticBatteryOutput)) {
                remaining = remaining.subtract(sink.port().insert(stack.key(), remaining, SIMULATE));
            }
        }
        ValineAmount accepted = total.subtract(remaining);
        if (accepted.compareTo(buffered) > 0) {
            return accepted.subtract(buffered);
        }
        if (total.compareTo(ValineAmount.ONE) < 0) {
            for (Endpoint<K> sink : sinks) {
                if (sink.acceptsFrom(source.pos(), automaticBatteryOutput)
                      && sink.port().insert(stack.key(), ValineAmount.ONE, SIMULATE).equals(ValineAmount.ONE)) {
                    // A whole-unit receiver needs multiple native pulls to reach one unit.
                    return offered;
                }
            }
        }
        return ValineAmount.ZERO;
    }

    static <K> void flush(ResourcePort<K> buffer, @Nullable BlockPos origin, List<Endpoint<K>> sinks,
          boolean automaticBatteryOutput) {
        List<ValineStack<K>> snapshots = buffer.contents();
        if (snapshots.isEmpty()) {
            return;
        }
        ValineStack<K> stack = snapshots.get(0);
        ValineAmount remaining = stack.amount();
        for (Endpoint<K> sink : sinks) {
            if (remaining.isZero()) {
                break;
            }
            if (sink.acceptsFrom(origin, automaticBatteryOutput)) {
                ValineAmount accepted = sink.port().insert(stack.key(), remaining, EXECUTE);
                if (!accepted.isZero()) {
                    buffer.extract(stack.key(), accepted, EXECUTE);
                    remaining = remaining.subtract(accepted);
                }
            }
        }
    }
}
