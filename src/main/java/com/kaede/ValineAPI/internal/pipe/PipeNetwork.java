package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineStack;
import com.kaede.ValineAPI.internal.pipe.PipeTransfers.Endpoint;
import com.kaede.ValineAPI.internal.pipe.ResourceChannel.Buffer;
import com.kaede.ValineAPI.internal.resource.ResourceKind;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import com.kaede.ValineAPI.internal.storage.StorageBlockEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import static com.kaede.ValineAPI.api.TransferAction.EXECUTE;
import static com.kaede.ValineAPI.api.TransferAction.SIMULATE;
import static com.kaede.ValineAPI.internal.pipe.PipeConnections.rotate;

/** Scans each loaded, connected component once per resource per server tick. */
final class PipeNetwork<K> {
    private final List<Pull<K>> sources = new ArrayList<>();
    private final List<Pull<K>> storageSources = new ArrayList<>();
    private final List<Endpoint<K>> storageInputs = new ArrayList<>();
    private final List<Endpoint<K>> machines = new ArrayList<>();

    private record Pull<K>(ResourceChannel<K> pipe, Endpoint<K> source, boolean explicit) {}

    static <K> void tick(Level level, ResourceChannel<K> root, ResourceKind<K> kind) {
        var network = new PipeNetwork<K>();
        var pipes = PipeConnections.scan(level, root, other -> other.resource(kind), network::connect);
        network.route(pipes, level.getGameTime());
    }

    private boolean connect(ResourceChannel<K> pipe, BlockEntity neighbor, Direction facing, PipeMode mode) {
        var port = pipe.kind.findPort(neighbor, facing);
        if (port.isEmpty()) {
            return false;
        }
        var endpoint = new Endpoint<>(neighbor.getBlockPos(), port.get());
        if (neighbor instanceof StorageBlockEntity<?>) {
            if (mode != PipeMode.PUSH) {
                storageSources.add(new Pull<>(pipe, endpoint, mode == PipeMode.PULL));
            }
            if (mode != PipeMode.PULL) {
                storageInputs.add(endpoint);
            }
        } else if (mode == PipeMode.PULL) {
            sources.add(new Pull<>(pipe, endpoint, true));
        } else {
            machines.add(endpoint);
        }
        return true;
    }

    private boolean hasStorage() {
        return !storageSources.isEmpty() || !storageInputs.isEmpty();
    }

    // An external extractor can run before the first tick or right after a connection changes.
    // Inspect live storage connections without advancing a network or consulting other machines.
    static <K> ResourcePort<K> outputPort(ResourceChannel<K> root, BlockPos destination) {
        Level level = root.owner.getLevel();
        if (!root.routing && level != null && !level.isClientSide && !root.owner.isRemoved()) {
            var network = new PipeNetwork<K>();
            var pipes = PipeConnections.inspect(level, root, other -> other.resource(root.kind),
                  (pipe, neighbor, face, mode) -> neighbor instanceof StorageBlockEntity<?> && network.connect(pipe, neighbor, face, mode));
            for (ResourceChannel<K> pipe : pipes) {
                if (pipe.output != null && !destination.equals(pipe.output.origin) && !pipe.output.port().contents().isEmpty()) {
                    return pipe.output.port();
                }
            }
            for (Pull<K> pull : network.storageSources) {
                var source = pull.source();
                if (!source.pos().equals(destination) && !source.port().contents().isEmpty()) {
                    return source.port();
                }
            }
            if (!network.hasStorage()) {
                for (ResourceChannel<K> pipe : pipes) {
                    if (!destination.equals(pipe.input.origin) && !pipe.input.port().contents().isEmpty()) {
                        return pipe.input.port();
                    }
                }
            }
        }
        return new ResourcePort<>(List::of, (key, amount, action) -> ValineAmount.ZERO,
              (key, amount, action) -> ValineAmount.ZERO);
    }

    private void route(List<ResourceChannel<K>> pipes, long tick) {
        if (machines.isEmpty() && storageInputs.isEmpty()) {
            return;
        }
        rotate(machines, tick);
        rotate(storageInputs, tick);
        rotate(sources, tick);
        rotate(storageSources, tick);
        rotate(pipes, tick);
        pipes.forEach(pipe -> pipe.routing = true);
        try {
            // Even an incompatible or output-only tank prevents direct producer-to-machine delivery.
            List<Endpoint<K>> inputs = hasStorage() ? storageInputs : machines;
            for (ResourceChannel<K> pipe : pipes) {
                flush(pipe.input, inputs);
                if (pipe.output != null) {
                    flush(pipe.output, machines);
                }
            }
            if (!inputs.isEmpty()) {
                for (Pull<K> pull : sources) {
                    pull(pull.pipe().input, pull.source(), inputs);
                }
            }
            for (Pull<K> pull : storageSources) {
                // Only an explicitly configured source may transfer between storage blocks.
                if (!machines.isEmpty()) {
                    pull(pull.pipe().outputBuffer(), pull.source(), machines);
                }
                if (pull.explicit() && !storageInputs.isEmpty()) {
                    pull(pull.pipe().input, pull.source(), storageInputs);
                }
            }
        } finally {
            pipes.forEach(pipe -> pipe.routing = false);
        }
    }

    private void flush(Buffer<K> buffer, List<Endpoint<K>> sinks) {
        if (!sinks.isEmpty()) {
            PipeTransfers.flush(buffer.port(), buffer.origin, sinks);
        }
    }

    private void pull(Buffer<K> buffer, Endpoint<K> source, List<Endpoint<K>> sinks) {
        for (ValineStack<K> stack : source.port().contents()) {
            List<ValineStack<K>> contents = buffer.port().contents();
            ValineAmount buffered = ValineAmount.ZERO;
            if (!contents.isEmpty()) {
                ValineStack<K> current = contents.get(0);
                if (current.amount().whole().signum() != 0 || !current.key().equals(stack.key())
                      || (buffer.origin != null && !source.pos().equals(buffer.origin))) {
                    continue;
                }
                buffered = current.amount();
            }
            ValineAmount requested = PipeTransfers.plan(source, stack, buffered, sinks);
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
                buffer.store(stack.key(), extracted, source.pos());
                PipeTransfers.flush(buffer.port(), buffer.origin, sinks);
                if (!buffer.port().contents().isEmpty()) {
                    break;
                }
            }
        }
    }
}
