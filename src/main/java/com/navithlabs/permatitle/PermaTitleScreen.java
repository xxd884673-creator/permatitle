package com.navithlabs.permatitle;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class PermaTitleScreen extends Screen {

    // Servidor al que entra el botón JUGAR
    private static final String SERVER_NAME = "PermaSafio4";
    private static final String SERVER_IP = "permasafio4.holy.gg";

    private static final String TEX = "textures/gui/title/";
    private static final ResourceLocation BG = tex("background.png");
    private static final ResourceLocation LOGO = tex("logo.png");
    private static final int BG_W = 1919, BG_H = 980;
    private static final int LOGO_W = 1022, LOGO_H = 702;
    private static final int BTN_TEX_W = 560, BTN_TEX_H = 96;

    // Rectángulo donde se dibuja el fondo (modo "cover")
    private int bgX, bgY, bgW, bgH;

    public PermaTitleScreen() {
        super(Component.literal("PermaSafio4"));
    }

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(PermaTitle.MODID, TEX + name);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    private void computeLayout() {
        double scale = Math.max((double) this.width / BG_W, (double) this.height / BG_H);
        bgW = (int) Math.ceil(BG_W * scale);
        bgH = (int) Math.ceil(BG_H * scale);
        bgX = (this.width - bgW) / 2;
        bgY = (this.height - bgH) / 2;
    }

    @Override
    protected void init() {
        computeLayout();
        int cx = bgX + (int) (bgW * 0.317);
        int bh = Math.max(24, (int) (bgH * 0.06));
        int bw = bh * BTN_TEX_W / BTN_TEX_H;

        int yPlay = bgY + (int) (bgH * 0.567);
        int yOpt = bgY + (int) (bgH * 0.658);
        int yExit = bgY + (int) (bgH * 0.752);

        this.addRenderableWidget(new ImageButton(cx - bw / 2, yPlay - bh / 2, bw, bh,
                Component.literal("JUGAR"), tex("btn_play.png"), tex("btn_play_hover.png"),
                b -> this.connectToServer()));
        this.addRenderableWidget(new ImageButton(cx - bw / 2, yOpt - bh / 2, bw, bh,
                Component.literal("OPCIONES"), tex("btn_options.png"), tex("btn_options_hover.png"),
                b -> this.minecraft.setScreen(new OptionsScreen(this, this.minecraft.options))));
        this.addRenderableWidget(new ImageButton(cx - bw / 2, yExit - bh / 2, bw, bh,
                Component.literal("SALIR"), tex("btn_exit.png"), tex("btn_exit_hover.png"),
                b -> this.minecraft.stop()));
    }

    /** Entra directo al servidor. */
    private void connectToServer() {
        ServerData data = new ServerData(SERVER_NAME, SERVER_IP, ServerData.Type.OTHER);
        ConnectScreen.startConnecting(this, this.minecraft, ServerAddress.parseString(SERVER_IP), data, false, null);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        computeLayout();
        RenderSystem.enableBlend();
        g.blit(BG, bgX, bgY, bgW, bgH, 0f, 0f, BG_W, BG_H, BG_W, BG_H);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick); // fondo + botones

        // Logo PermaSafio4 (misma posición que el logo original de la captura)
        int cx = bgX + (int) (bgW * 0.317);
        int lw = (int) (bgW * 0.245);
        int lh = lw * LOGO_H / LOGO_W;
        int ly = bgY + (int) (bgH * 0.250) - lh / 2;
        RenderSystem.enableBlend();
        g.blit(LOGO, cx - lw / 2, ly, lw, lh, 0f, 0f, LOGO_W, LOGO_H, LOGO_W, LOGO_H);
    }

    /** Botón que dibuja una textura (normal / hover), sin fondo. */
    private static class ImageButton extends Button {
        private final ResourceLocation normal, hover;

        ImageButton(int x, int y, int w, int h, Component msg,
                    ResourceLocation normal, ResourceLocation hover, OnPress onPress) {
            super(x, y, w, h, msg, onPress, DEFAULT_NARRATION);
            this.normal = normal;
            this.hover = hover;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            RenderSystem.enableBlend();
            ResourceLocation t = this.isHoveredOrFocused() ? hover : normal;
            g.blit(t, this.getX(), this.getY(), this.width, this.height,
                    0f, 0f, BTN_TEX_W, BTN_TEX_H, BTN_TEX_W, BTN_TEX_H);
        }
    }
}
