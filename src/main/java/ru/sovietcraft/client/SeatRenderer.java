package ru.sovietcraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/**
 * Сидушка невидима, но рендерер обязан существовать — иначе клиент падает при её появлении.
 * Тип сущности не называется: клиенту достаточно {@link Entity}, и он не зависит
 * от серверного класса сидушки.
 */
public class SeatRenderer extends EntityRenderer<Entity> {
    public SeatRenderer(EntityRendererProvider.Context ctx) { super(ctx); }

    @Override
    public void render(Entity entity, float yaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) { }

    @Override
    public ResourceLocation getTextureLocation(Entity entity) {
        return ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    }
}
