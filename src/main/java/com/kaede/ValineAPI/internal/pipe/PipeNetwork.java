package com.kaede.ValineAPI.internal.pipe;


import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineStack;
import com.kaede.ValineAPI.internal.pipe.PipeTransfers.Endpoint;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import com.kaede.ValineAPI.internal.resource.ResourceKind;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import static com.kaede.ValineAPI.api.TransferAction.EXECUTE;
import static com.kaede.ValineAPI.api.TransferAction.SIMULATE;

/** Scans each loaded, connected component once per server tick. */
final class PipeNetwork<K> {
    private static final Direction[] SIDES = Direction.values();
    private final List<PipeBlockEntity<K>> pipes = new ArrayList<>();
    private final List<Pull<K>> sources = new ArrayList<>();
    private final List<Pull<K>> batterySources = new ArrayList<>();
    private final List<Endpoint<K>> sinks = new ArrayList<>();
    private boolean hasNonBatterySink;

    private record Pull<K>(PipeBlockEntity<K> pipe, Endpoint<K> source) {}

    static <K> void tick(Level level, PipeBlockEntity<K> root, ResourceKind<K> kind) {
        PipeNetwork<K> network = new PipeNetwork<>();
        network.scan(level, root, kind);
        network.route(level.getGameTime());
    }

    private void scan(Level level, PipeBlockEntity<K> root, ResourceKind<K> kind) {
        long time = level.getGameTime();
        root.lastScan = time;
        pipes.add(root);
        for (int i = 0; i < pipes.size(); i++) {
            PipeBlockEntity<K> pipe = pipes.get(i);
            int connections = 0;
            for (Direction side : SIDES) {
                if (connect(level, pipe, kind, side, time)) {
                    connections |= 1 << side.get3DDataValue();
                }
            }
            pipe.updateConnections(level, connections);
        }
    }

    private boolean connect(Level level, PipeBlockEntity<K> pipe, ResourceKind<K> kind, Direction side, long time) {
        PipeMode mode = pipe.mode(side);
        BlockPos nextPos = pipe.getBlockPos().relative(side);
        if (mode == PipeMode.NONE || !level.hasChunkAt(nextPos)) {
            return false;
        }
        Direction facing = side.getOpposite();
        BlockEntity neighbor = level.getBlockEntity(nextPos);
        if (neighbor instanceof PipeBlockEntity<?> other) {
            PipeBlockEntity<K> nextPipe = other.asKind(kind);
            if (mode != PipeMode.NORMAL || nextPipe == null || nextPipe.mode(facing) != PipeMode.NORMAL) {
                return false;
            }
            if (nextPipe.lastScan != time) {
                nextPipe.lastScan = time;
                pipes.add(nextPipe);
            }
            return true;
        }
        if (neighbor == null || neighbor.isRemoved()) {
            return false;
        }
        Optional<ResourcePort<K>> port = kind.findPort(neighbor, facing);
        if (port.isEmpty()) {
            return false;
        }
        boolean battery = kind == ResourceKind.ENERGY && neighbor.getBlockState().is(ValineRegistries.ENERGY_BATTERY.get());
        Endpoint<K> endpoint = new Endpoint<>(nextPos, port.get(), battery);
        if (mode == PipeMode.PULL) {
            sources.add(new Pull<>(pipe, endpoint));
        } else {
            sinks.add(endpoint);
            hasNonBatterySink |= !battery;
            if (battery && mode == PipeMode.NORMAL) {
                batterySources.add(new Pull<>(pipe, endpoint));
            }
        }
        return true;
    }

    private void route(long tick) {
        if (sinks.isEmpty()) {
            return;
        }
        rotate(sinks, tick);
        rotate(sources, tick);
        rotate(pipes, tick);
        pipes.forEach(pipe -> pipe.routing = true);
        try {
            for (PipeBlockEntity<K> pipe : pipes) {
                if (hasNonBatterySink || !pipe.automaticBatteryOutput) {
                    PipeTransfers.flush(pipe.port(), pipe.origin, sinks, pipe.automaticBatteryOutput);
                }
            }
            for (Pull<K> pull : sources) {
                pull(pull.pipe(), pull.source(), false);
            }
            if (hasNonBatterySink) {
                rotate(batterySources, tick);
                for (Pull<K> pull : batterySources) {
                    pull(pull.pipe(), pull.source(), true);
                }
            }
        } finally {
            pipes.forEach(pipe -> pipe.routing = false);
        }
    }

    private void pull(PipeBlockEntity<K> pipe, Endpoint<K> source, boolean automaticBatteryOutput) {
        for (ValineStack<K> stack : source.port().contents()) {
            List<ValineStack<K>> contents = pipe.port().contents();
            ValineAmount buffered = ValineAmount.ZERO;
            if (!contents.isEmpty()) {
                ValineStack<K> current = contents.get(0);
                if (current.amount().whole().signum() != 0 || !current.key().equals(stack.key())
                      || (pipe.origin != null && !source.pos().equals(pipe.origin))) {
                    continue;
                }
                buffered = current.amount();
            }
            ValineAmount requested = PipeTransfers.plan(source, stack, buffered, sinks, automaticBatteryOutput);
            if (requested.isZero()) {
                continue;
            }
            if (buffered.isZero() && requested.whole().signum() == 0 && stack.amount().whole().signum() > 0
                  && source.port().extract(stack.key(), requested, SIMULATE).isZero()) {
                // A whole-unit source can supply one full unit and defer any undelivered fraction.
                requested = ValineAmount.ONE;
            }
            ValineAmount extracted = source.port().extract(stack.key(), requested, EXECUTE);
            if (!extracted.isZero()) {
                pipe.storePulled(stack.key(), extracted, source.pos(), automaticBatteryOutput);
                PipeTransfers.flush(pipe.port(), pipe.origin, sinks, automaticBatteryOutput);
                if (!pipe.port().contents().isEmpty()) {
                    break;
                }
            }
        }
    }

    private static void rotate(List<?> list, long tick) {
        if (list.size() > 1) {
            Collections.rotate(list, -Math.floorMod(tick, list.size()));
        }
    }
}
