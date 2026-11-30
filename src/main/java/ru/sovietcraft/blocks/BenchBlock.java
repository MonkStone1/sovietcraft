package ru.sovietcraft.blocks;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.sovietcraft.Bench;
import ru.sovietcraft.blocks.BenchBlock.BenchPart;

/** Лавочка у подъезда: теперь двойная (2 блока как кровать/дверь), сесть, семечки, газета. */
public class BenchBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<BenchBlock> CODEC = simpleCodec(BenchBlock::new);

    public enum BenchPart implements net.minecraft.util.StringRepresentable {
        LEFT, RIGHT;
        @Override public String getSerializedName() { return name().toLowerCase(); }
    }
    public static final EnumProperty<BenchPart> PART = EnumProperty.create("part", BenchPart.class);

    private static final VoxelShape NS = Block.box(0, 0, 3, 16, 15, 13);
    private static final VoxelShape EW = Block.box(3, 0, 0, 13, 15, 16);

    public BenchBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, BenchPart.LEFT));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    public static Direction getNeighbourDirection(BlockState state) {
        Direction facing = state.getValue(FACING);
        BenchPart part = state.getValue(PART);
        // Bench extends along axis perpendicular to facing
        // For NORTH/SOUTH facing, bench is EAST-WEST, LEFT at origin, RIGHT at EAST (positive X)
        // For EAST/WEST facing, bench is NORTH-SOUTH, LEFT at origin, RIGHT at SOUTH (positive Z)
        boolean isZ = facing.getAxis() == Direction.Axis.Z;
        if (part == BenchPart.LEFT) {
            return isZ ? Direction.EAST : Direction.SOUTH;
        } else {
            return isZ ? Direction.WEST : Direction.NORTH;
        }
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        BlockPos pos = ctx.getClickedPos();
        BlockPos otherPos = pos.relative(getNeighbourDirection(defaultBlockState().setValue(FACING, facing).setValue(PART, BenchPart.LEFT)));
        Level level = ctx.getLevel();
        if (!level.getBlockState(otherPos).canBeReplaced(ctx)) return null;
        return defaultBlockState().setValue(FACING, facing).setValue(PART, BenchPart.LEFT);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) {
            BlockPos otherPos = pos.relative(getNeighbourDirection(state));
            level.setBlock(otherPos, state.setValue(PART, BenchPart.RIGHT), 3);
        }
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        BenchPart part = state.getValue(PART);
        Direction toOther = getNeighbourDirection(state);
        if (direction == toOther) {
            return neighborState.is(this) && neighborState.getValue(PART) != part ? state : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            BenchPart part = state.getValue(PART);
            Direction dir = getNeighbourDirection(state);
            BlockPos otherPos = pos.relative(dir);
            BlockState otherState = level.getBlockState(otherPos);
            if (otherState.is(this) && otherState.getValue(PART) != part) {
                level.setBlock(otherPos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? NS : EW;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide && player instanceof ServerPlayer sp) Bench.withItem(sp, stack);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp) Bench.sit(sp, state, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
