package com.kaede.ValineAPI.internal.pipe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Discovers loaded pipes and their sided endpoints. */
final class PipeConnections {
    private static final Direction[] SIDES = Direction.values();

    private PipeConnections() {}

    @FunctionalInterface
    interface EndpointVisitor<P> {
        boolean connect(P pipe, BlockEntity neighbor, Direction facing, PipeMode mode);
    }

    static <P extends PipeChannel> List<P> scan(Level level, P root,
          Function<PipeBlockEntity, P> match, EndpointVisitor<P> visitor) {
        return discover(level, root, match, visitor, true);
    }

    static <P extends PipeChannel> List<P> inspect(Level level, P root,
          Function<PipeBlockEntity, P> match, EndpointVisitor<P> visitor) {
        return discover(level, root, match, visitor, false);
    }

    private static <P extends PipeChannel> List<P> discover(Level level, P root,
          Function<PipeBlockEntity, P> match, EndpointVisitor<P> visitor, boolean updateConnections) {
        long time = level.getGameTime();
        var pipes = new ArrayList<P>();
        Set<P> visited = updateConnections ? null : new HashSet<>();
        if (updateConnections) {
            root.lastScan = time;
        } else {
            visited.add(root);
        }
        pipes.add(root);
        for (int index = 0; index < pipes.size(); index++) {
            P pipe = pipes.get(index);
            int connections = 0;
            for (Direction side : SIDES) {
                PipeMode mode = pipe.owner.mode(side);
                BlockPos pos = pipe.owner.getBlockPos().relative(side);
                if (mode == PipeMode.NONE || !level.hasChunkAt(pos)) {
                    continue;
                }
                BlockEntity neighbor = level.getBlockEntity(pos);
                if (neighbor == null || neighbor.isRemoved()) {
                    continue;
                }
                Direction facing = side.getOpposite();
                if (neighbor instanceof PipeBlockEntity other) {
                    P next = match.apply(other);
                    if (mode != PipeMode.NORMAL || next == null || next.owner.mode(facing) != PipeMode.NORMAL) {
                        continue;
                    }
                    if (updateConnections ? next.lastScan != time : visited.add(next)) {
                        if (updateConnections) {
                            next.lastScan = time;
                        }
                        pipes.add(next);
                    }
                } else if (!visitor.connect(pipe, neighbor, facing, mode)) {
                    continue;
                }
                connections |= 1 << side.get3DDataValue();
            }
            if (updateConnections) {
                pipe.connections = connections;
                pipe.owner.updateConnections(level);
            }
        }
        return pipes;
    }

    static void rotate(List<?> list, long tick) {
        if (list.size() > 1) {
            Collections.rotate(list, -Math.floorMod(tick, list.size()));
        }
    }
}
