package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import com.kaede.ValineAPI.internal.resource.ResourceKind;
import java.util.function.BiFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class PipeBlock extends BaseEntityBlock {
    private static final Direction[] SIDES = Direction.values();
    private static final VoxelShape[] PIPE_SHAPES = makeShapes();
    private static final double CENTER_HALF_WIDTH = 3.0 / 16.0;
    private final BiFunction<BlockPos, BlockState, PipeBlockEntity> factory;

    public <K> PipeBlock(ResourceKind<K> kind) {
        this((pos, state) -> new PipeBlockEntity(pos, state, false, kind));
    }

    private PipeBlock(BiFunction<BlockPos, BlockState, PipeBlockEntity> factory) {
        super(Properties.of().strength(1.5f, 5.0f).sound(SoundType.METAL).noOcclusion());
        this.factory = factory;
        registerDefaultState(withConnections(stateDefinition.any(), 0));
    }

    public static PipeBlock items() {
        return new PipeBlock((pos, state) -> new PipeBlockEntity(pos, state, true));
    }

    public static PipeBlock universal() {
        return new PipeBlock((pos, state) -> new PipeBlockEntity(pos, state, true,
              ResourceKind.ENERGY, ResourceKind.FLUID, ResourceKind.GAS));
    }

    private static BooleanProperty connection(Direction side) {
        return switch (side) {
            case DOWN -> BlockStateProperties.DOWN;
            case UP -> BlockStateProperties.UP;
            case NORTH -> BlockStateProperties.NORTH;
            case SOUTH -> BlockStateProperties.SOUTH;
            case WEST -> BlockStateProperties.WEST;
            case EAST -> BlockStateProperties.EAST;
        };
    }

    static BlockState withConnections(BlockState state, int connections) {
        for (Direction side : SIDES) {
            state = state.setValue(connection(side), (connections & (1 << side.get3DDataValue())) != 0);
        }
        return state;
    }

    public static Direction wrenchSide(BlockState state, BlockHitResult hit) {
        Vec3 offset = hit.getLocation().subtract(Vec3.atCenterOf(hit.getBlockPos()));
        Direction arm = Direction.getNearest(offset.x, offset.y, offset.z);
        double alongArm = Math.abs(arm.getAxis().choose(offset.x, offset.y, offset.z));
        if (alongArm > CENTER_HALF_WIDTH + 1.0E-7 && state.getValue(connection(arm))) {
            return arm;
        }
        return hit.getDirection();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        for (Direction side : SIDES) {
            builder.add(connection(side));
        }
    }

    private static VoxelShape[] makeShapes() {
        VoxelShape[] arms = {
              Shapes.or(box(6, 0, 6, 10, 5, 10), box(5.5, 1, 5.5, 10.5, 2, 10.5)),
              Shapes.or(box(6, 11, 6, 10, 16, 10), box(5.5, 14, 5.5, 10.5, 15, 10.5)),
              Shapes.or(box(6, 6, 0, 10, 10, 5), box(5.5, 5.5, 1, 10.5, 10.5, 2)),
              Shapes.or(box(6, 6, 11, 10, 10, 16), box(5.5, 5.5, 14, 10.5, 10.5, 15)),
              Shapes.or(box(0, 6, 6, 5, 10, 10), box(1, 5.5, 5.5, 2, 10.5, 10.5)),
              Shapes.or(box(11, 6, 6, 16, 10, 10), box(14, 5.5, 5.5, 15, 10.5, 10.5))
        };
        VoxelShape[] shapes = new VoxelShape[1 << SIDES.length];
        for (int mask = 0; mask < shapes.length; mask++) {
            VoxelShape shape = box(5, 5, 5, 11, 11, 11);
            for (int i = 0; i < arms.length; i++) {
                if ((mask & (1 << i)) != 0) {
                    shape = Shapes.or(shape, arms[i]);
                }
            }
            shapes[mask] = shape;
        }
        return shapes;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask = 0;
        for (Direction side : SIDES) {
            if (state.getValue(connection(side))) {
                mask |= 1 << side.get3DDataValue();
            }
        }
        return PIPE_SHAPES[mask];
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public PipeBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return factory.apply(pos, state);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moved) {
        if (!level.isClientSide && !state.is(replacement.getBlock())
              && level.getBlockEntity(pos) instanceof PipeBlockEntity pipe && pipe.items != null) {
            pipe.items.drop(level);
        }
        super.onRemove(state, level, pos, replacement, moved);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ValineRegistries.PIPE_ENTITY.get(), PipeBlockEntity::tick);
    }
}
