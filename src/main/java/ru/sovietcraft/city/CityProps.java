package ru.sovietcraft.city;

import ru.sovietcraft.blocks.BenchBlock;
import ru.sovietcraft.blocks.RadioBlock;
import ru.sovietcraft.blocks.SodaBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import ru.sovietcraft.ModBlocks;
import ru.sovietcraft.Posters;

import static ru.sovietcraft.city.CityGeometry.*;

/**
 * Строит корпуса, внутреннее убранство и дворовые объекты по локальным координатам через Pen.
 * Геометрические данные и пиксельный шрифт находятся в отдельных классах домена города.
 */
/** Мелкие блоки и дворовые предметы: ступени, фонари, кровати, лавочки и автомат газировки. */
final class CityProps {
    private CityProps() { }

    static BlockState s(Block block) { return block.defaultBlockState(); }

    static BlockState stair(Direction facing) {
        return s(Blocks.STONE_BRICK_STAIRS).setValue(StairBlock.FACING, facing);
    }

    static BlockState hangingLantern() {
        return s(Blocks.LANTERN).setValue(BlockStateProperties.HANGING, true);
    }

    static BlockState oakStair(Direction facing) {
        return s(Blocks.OAK_STAIRS).setValue(StairBlock.FACING, facing);
    }

    static static BlockState radio(Direction facing) {
        return ModBlocks.RADIO.defaultBlockState().setValue(RadioBlock.FACING, facing).setValue(RadioBlock.LIT, true);
    }

    static static BlockState facing(Block block, Direction d) {
        return block.defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, d);
    }

    static void bed(Pen p, int x, int y, int zFoot, Direction facing) {
        BlockState foot = s(Blocks.RED_BED).setValue(BedBlock.FACING, facing).setValue(BedBlock.PART, BedPart.FOOT);
        BlockState head = s(Blocks.RED_BED).setValue(BedBlock.FACING, facing).setValue(BedBlock.PART, BedPart.HEAD);
        p.set(x, y, zFoot, foot);
        p.set(x, y, zFoot + facing.getStepZ(), head);
    }

    static void lamp(Pen c, int x, int z) {
        c.fill(x, 1, z, x, 3, z, s(Blocks.ANDESITE_WALL));
        c.set(x, 4, z, s(Blocks.LANTERN));
    }

    static void hang(Pen b, int x, int y, int z, Direction facing, String name) {
        Posters.hang(b.level, b.pos(x, y, z), facing, name);
    }

    static void placeDoubleBench(Pen c, int x, int z, Direction facing) {
        BlockState left = ModBlocks.BENCH.defaultBlockState().setValue(BenchBlock.FACING, facing).setValue(BenchBlock.PART, BenchBlock.BenchPart.LEFT);
        Direction toRight = BenchBlock.getNeighbourDirection(left);
        BlockPos leftPos = c.pos(x, 1, z);
        BlockPos rightPos = leftPos.relative(toRight);
        c.level.setBlock(leftPos, left, 2);
        BlockState right = left.setValue(BenchBlock.PART, BenchBlock.BenchPart.RIGHT);
        c.level.setBlock(rightPos, right, 2);
    }

    static void placeSodaMachine(Pen b, int x, int y, int z, Direction facing) {
        BlockState lower = ModBlocks.SODA_MACHINE.defaultBlockState().setValue(SodaBlock.FACING, facing).setValue(SodaBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upper = lower.setValue(SodaBlock.HALF, DoubleBlockHalf.UPPER);
        b.set(x, y, z, lower);
        b.level.setBlock(b.pos(x, y + 1, z), upper, 2);
    }
}
