package com.example.rivalbots;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.util.Identifier;

public class RivalBotsClient implements ClientModInitializer {
    private static final Identifier STEVE_TEXTURE = new Identifier("textures/entity/player/wide/steve.png");

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(RivalBotsMod.RIVAL_BOT, ctx ->
            new BipedEntityRenderer<RivalBotEntity, BipedEntityModel<RivalBotEntity>>(
                ctx,
                new BipedEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER)),
                0.5f
            ) {
                {
                    this.addFeature(new ArmorFeatureRenderer<>(
                        this,
                        new BipedEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_INNER_ARMOR)),
                        new BipedEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_OUTER_ARMOR)),
                        ctx.getModelManager()
                    ));
                }

                @Override
                public Identifier getTexture(RivalBotEntity entity) {
                    return STEVE_TEXTURE;
                }
            }
        );
    }
}
