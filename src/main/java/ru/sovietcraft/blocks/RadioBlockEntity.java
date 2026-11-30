package ru.sovietcraft.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import ru.sovietcraft.ModBlockEntities;
import ru.sovietcraft.Radio;

/** Нужен только для учёта: {@link Radio} знает, где стоят радиоточки, не сканируя мир. */
public class RadioBlockEntity extends BlockEntity {
    public RadioBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RADIO, pos, state);
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (level instanceof ServerLevel) Radio.register(this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        Radio.unregister(this);
    }
}
