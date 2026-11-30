package ru.sovietcraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import ru.sovietcraft.Seat;

/** Сидушка невидима, но рендерер обязан существовать — иначе клиент падает при её появлении. */
public class SeatRenderer extends EntityRenderer<Seat> {
    public SeatRenderer(EntityRendererProvider.Context ctx) { super(ctx); }

    @Override
    public void render(Seat entity, float yaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) { }

    @Override
    public ResourceLocation getTextureLocation(Seat entity) {
        return ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    }
}
