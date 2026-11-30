package ru.sovietcraft.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import ru.sovietcraft.ModEntities;

/** Рисует статичных служебных мобов как людей (без этого клиент падает при их появлении). */
public class NpcRenderer extends HumanoidMobRenderer<ModEntities.SovietNpc, HumanoidModel<ModEntities.SovietNpc>> {
    private static final ResourceLocation STEVE =
        ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");
    private static final ResourceLocation CANTEEN =
        ResourceLocation.withDefaultNamespace("textures/entity/player/wide/makena.png");

    public NpcRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER)), 0.5f);
    }

    @Override
    public ResourceLocation getTextureLocation(ModEntities.SovietNpc entity) {
        return entity.getType() == ModEntities.CANTEEN_WORKER ? CANTEEN : STEVE;
    }
}
