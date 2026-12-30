package com.example.rivalbots;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.entity.ZombieEntityRenderer;

public class RivalBotsClient implements ClientModInitializer {
    @Override
    @SuppressWarnings("unchecked")
    public void onInitializeClient() {
        EntityRendererRegistry.register(RivalBotsMod.RIVAL_BOT, ZombieEntityRenderer::new);
    }
}