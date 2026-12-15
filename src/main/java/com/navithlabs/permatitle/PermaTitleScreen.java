package com.navithlabs.permatitle;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class PermaTitleScreen extends Screen {

    // Servidor al que entra el botón JUGAR
    private static final String SERVER_NAME = "PermaSafio4";
    private static final String SERVER_IP = "permasafio4.holy.gg";

    private static final String TEX = "textures/gui/title/";
    private static final ResourceLocation BG_STATIC = tex("background.png");   // respaldo si falla la animación
    private static final ResourceLocation LOGO = tex("logo.png");
    private static final int BG_W = 854, BG_H = 480;
    private static final int LOGO_W = 1022, LOGO_H = 702;
    private static final int BTN_TEX_W = 560, BTN_TEX_H = 96;

    // Animación del fondo: fotogramas anim/f_000.png ... ida y vuelta
    private static final int FRAMES = 36;
    private static final double FPS = 12.0;

    // Tiempos de las animaciones de entrada (ms)
    private static final long FADE_IN_MS = 450;
    private static final long LOGO_DELAY_MS = 100, LOGO_DUR_MS = 600;
    private static final long BTN_DELAY_MS = 250, BTN_STAGGER_MS = 110, BTN_DUR_MS = 400;

    // Cada cuánto se vuelve a consultar el estado del servidor (ms)
    private static final long STATUS_REFRESH_MS = 30_000;

    private int bgX, bgY, bgW, bgH;

    // ---- Fondo animado ----
    private DynamicTexture animTex;
    private ResourceLocation animLoc;
    private int shownFrame = -1;
    private boolean animFailed = false;
    private CompletableFuture<NativeImage> pending;   // fotograma que se está decodificando en segundo plano
    private int pendingIdx = -1;

    // ---- Animaciones de entrada ----
    private final long openedAt = Util.getMillis();
    private final List<ImageButton> buttons = new ArrayList<>();

    // ---- Estado del servidor ----
    private final ServerData statusData = new ServerData(SERVER_NAME, SERVER_IP, ServerData.Type.OTHER);
    private ServerStatusPinger pinger;
    private long lastStatusPing = Long.MIN_VALUE;
    private int statusX, statusY, statusW, statusH;
    private long copiedUntil = 0;
    private int btnBottom;

    public PermaTitleScreen() {
        super(Component.literal("PermaSafio4"));
    }

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(PermaTitle.MODID, TEX + name);
    }

    private static ResourceLocation frameLoc(int i) {
        return tex(String.format("anim/f_%03d.png", i));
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
        buttons.clear();

        if (animTex == null && !animFailed) {
            try {
                animTex = new DynamicTexture(BG_W, BG_H, false);
                animTex.setFilter(true, false);
                animLoc = ResourceLocation.fromNamespaceAndPath(PermaTitle.MODID, "dynamic/title_anim");
                this.minecraft.getTextureManager().register(animLoc, animTex);
            } catch (Throwable t) {
                animFailed = true;
            }
        }

        int cx = bgX + (int) (bgW * 0.317);
        int bh = Math.max(22, (int) (bgH * 0.052));
        int bw = bh * BTN_TEX_W / BTN_TEX_H;

        int yPlay = bgY + (int) (bgH * 0.514);
        int yOpt = bgY + (int) (bgH * 0.597);
        int yExit = bgY + (int) (bgH * 0.681);
        btnBottom = yExit + bh / 2;

        addButton(new ImageButton(cx - bw / 2, yPlay - bh / 2, bw, bh,
                Component.literal("JUGAR"), tex("btn_play.png"), tex("btn_play_hover.png"),
                b -> this.connectToServer()));
        addButton(new ImageButton(cx - bw / 2, yOpt - bh / 2, bw, bh,
                Component.literal("OPCIONES"), tex("btn_options.png"), tex("btn_options_hover.png"),
                b -> this.minecraft.setScreen(new OptionsScreen(this, this.minecraft.options))));
        addButton(new ImageButton(cx - bw / 2, yExit - bh / 2, bw, bh,
                Component.literal("SALIR"), tex("btn_exit.png"), tex("btn_exit_hover.png"),
                b -> this.minecraft.stop()));

        if (pinger == null) pinger = new ServerStatusPinger();
    }

    private void addButton(ImageButton b) {
        buttons.add(b);
        this.addRenderableWidget(b);
    }

    @Override
    public void removed() {
        if (animLoc != null) {
            try {
                this.minecraft.getTextureManager().release(animLoc);
            } catch (Throwable ignored) {
            }
        }
        discardPending();
        if (pinger != null) {
            try {
                pinger.removeAll();
            } catch (Throwable ignored) {
            }
        }
        animTex = null;
        animLoc = null;
        shownFrame = -1;
    }

    /** Entra directo al servidor. */
    private void connectToServer() {
        ServerData data = new ServerData(SERVER_NAME, SERVER_IP, ServerData.Type.OTHER);
        ConnectScreen.startConnecting(this, this.minecraft, ServerAddress.parseString(SERVER_IP), data, false, null);
    }

    // =====================================================================
    //  Tick: estado del servidor
    // =====================================================================

    @Override
    public void tick() {
        if (pinger == null) return;
        try {
            pinger.tick();
            long now = Util.getMillis();
            if (now - lastStatusPing > STATUS_REFRESH_MS) {
                lastStatusPing = now;
                pinger.pingServer(statusData, () -> {}, () -> {});
            }
        } catch (Throwable t) {
            lastStatusPing = Util.getMillis(); // no reintentar en bucle
        }
    }

    // =====================================================================
    //  Fondo animado (los fotogramas se decodifican fuera del hilo principal)
    // =====================================================================

    private static int frameAt(long millis) {
        int period = 2 * (FRAMES - 1);
        int step = (int) ((millis * FPS / 1000.0) % period);
        return step < FRAMES ? step : period - step;
    }

    private NativeImage decode(int idx) {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(frameLoc(idx))) {
            return NativeImage.read(in);
        } catch (Throwable t) {
            return null;
        }
    }

    private void discardPending() {
        CompletableFuture<NativeImage> p = pending;
        pending = null;
        pendingIdx = -1;
        if (p != null) {
            p.thenAccept(img -> {
                if (img != null) img.close();
            });
        }
    }

    private void updateFrame() {
        if (animFailed || animTex == null) return;
        long now = Util.getMillis();
        int idx = frameAt(now);

        if (idx != shownFrame) {
            NativeImage img = null;
            if (pending != null && pendingIdx == idx) {
                if (pending.isDone()) {
                    img = pending.getNow(null);
                    pending = null;
                    pendingIdx = -1;
                    if (img == null) {
                        animFailed = true;
                        return;
                    }
                } // si aún no está listo, se sigue mostrando el fotograma anterior
            } else {
                discardPending();
                img = decode(idx); // respaldo síncrono (primer fotograma o si se saltaron frames)
                if (img == null) {
                    animFailed = true;
                    return;
                }
            }
            if (img != null) {
                try (NativeImage image = img) {
                    NativeImage px = animTex.getPixels();
                    if (px == null) throw new IllegalStateException("sin pixeles");
                    px.copyFrom(image);
                    animTex.upload();
                    shownFrame = idx;
                } catch (Throwable t) {
                    animFailed = true;
                    return;
                }
            }
        }

        // Prefetch del siguiente fotograma
        if (pending == null) {
            int next = frameAt(now + (long) (1000.0 / FPS));
            if (next != shownFrame) {
                pendingIdx = next;
                pending = CompletableFuture.supplyAsync(() -> decode(next), Util.backgroundExecutor());
            }
        }
    }

    // =====================================================================
    //  Render
    // =====================================================================

    private static float easeOut(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    private static float progress(long elapsed, long delay, long duration) {
        return easeOut((elapsed - delay) / (float) duration);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        computeLayout();
        updateFrame();
        RenderSystem.enableBlend();
        ResourceLocation bg = (!animFailed && animLoc != null && shownFrame >= 0) ? animLoc : BG_STATIC;
        g.blit(bg, bgX, bgY, bgW, bgH, 0f, 0f, BG_W, BG_H, BG_W, BG_H);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        long elapsed = now - openedAt;

        for (int i = 0; i < buttons.size(); i++) {
            buttons.get(i).appear = progress(elapsed, BTN_DELAY_MS + i * BTN_STAGGER_MS, BTN_DUR_MS);
        }

        super.render(g, mouseX, mouseY, partialTick); // fondo + botones

        // Logo: aparece con fundido y flota suavemente
        int cx = bgX + (int) (bgW * 0.317);
        int lw = (int) (bgW * 0.245);
        int lh = lw * LOGO_H / LOGO_W;
        int ly = bgY + (int) (bgH * 0.212) - lh / 2;
        float logoA = progress(elapsed, LOGO_DELAY_MS, LOGO_DUR_MS);
        float bob = (float) Math.sin(now / 1000.0 * 1.3) * bgH * 0.004f;
        float rise = (1f - logoA) * bgH * 0.02f;
        RenderSystem.enableBlend();
        g.pose().pushPose();
        g.pose().translate(0f, bob - rise, 0f);
        g.setColor(1f, 1f, 1f, logoA);
        g.blit(LOGO, cx - lw / 2, ly, lw, lh, 0f, 0f, LOGO_W, LOGO_H, LOGO_W, LOGO_H);
        g.setColor(1f, 1f, 1f, 1f);
        g.pose().popPose();

        renderServerStatus(g, cx, mouseX, mouseY, progress(elapsed, BTN_DELAY_MS + 3 * BTN_STAGGER_MS, BTN_DUR_MS));

        // Fundido desde negro al abrir la pantalla
        float fade = 1f - Mth.clamp(elapsed / (float) FADE_IN_MS, 0f, 1f);
        if (fade > 0.003f) {
            g.fill(0, 0, this.width, this.height, ((int) (fade * 255f) << 24));
        }
    }

    /** Línea bajo los botones: ● jugadores en línea · ping. Clic = copiar IP. */
    private void renderServerStatus(GuiGraphics g, int cx, int mouseX, int mouseY, float alpha) {
        if (alpha <= 0.02f) return;

        Component line;
        switch (statusData.state()) {
            case SUCCESSFUL -> line = Component.literal("● ").withStyle(ChatFormatting.GREEN)
                    .append(Component.literal(statusData.players != null ? String.valueOf(statusData.players.online()) : "0").withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" en línea").withStyle(ChatFormatting.GRAY))
                    .append(Component.literal("  " + statusData.ping + " ms").withStyle(ChatFormatting.DARK_GRAY));
            case UNREACHABLE -> line = Component.literal("● ").withStyle(ChatFormatting.RED)
                    .append(Component.literal("Servidor sin conexión").withStyle(ChatFormatting.GRAY));
            case INCOMPATIBLE -> line = Component.literal("● ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal("Versión incompatible").withStyle(ChatFormatting.GRAY));
            default -> line = Component.literal("● ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal("Comprobando servidor…").withStyle(ChatFormatting.GRAY));
        }

        int w = this.font.width(line);
        statusW = w;
        statusH = this.font.lineHeight;
        statusX = cx - w / 2;
        statusY = btnBottom + Math.max(8, statusH);

        int a = (int) (Mth.clamp(alpha, 0f, 1f) * 255f);
        if (a < 4) return;
        g.drawString(this.font, line, statusX, statusY, (a << 24) | 0xFFFFFF, true);

        boolean over = mouseX >= statusX - 2 && mouseX <= statusX + statusW + 2
                && mouseY >= statusY - 2 && mouseY <= statusY + statusH + 2;
        if (over) {
            boolean copied = Util.getMillis() < copiedUntil;
            g.renderTooltip(this.font,
                    Component.literal(copied ? "¡IP copiada!" : SERVER_IP + "  (clic para copiar)"),
                    mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && statusW > 0
                && mouseX >= statusX - 2 && mouseX <= statusX + statusW + 2
                && mouseY >= statusY - 2 && mouseY <= statusY + statusH + 2) {
            this.minecraft.keyboardHandler.setClipboard(SERVER_IP);
            copiedUntil = Util.getMillis() + 2000;
            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (super.keyPressed(keyCode, scanCode, modifiers)) return true;
        // Enter sin nada enfocado = JUGAR
        if ((keyCode == 257 || keyCode == 335) && this.getFocused() == null) {
            connectToServer();
            return true;
        }
        return false;
    }

    // =====================================================================
    //  Botón con texturas (normal / hover) y transición suave
    // =====================================================================

    private static class ImageButton extends Button {
        private final ResourceLocation normal, hover;
        float appear = 0f;      // 0..1, lo fija la pantalla (aparición escalonada)
        private float hoverT = 0f;
        private boolean wasOn = false, init = false;
        private long last = Util.getMillis();

        ImageButton(int x, int y, int w, int h, Component msg,
                    ResourceLocation normal, ResourceLocation hover, OnPress onPress) {
            super(x, y, w, h, msg, onPress, DEFAULT_NARRATION);
            this.normal = normal;
            this.hover = hover;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            long now = Util.getMillis();
            float dt = Math.min(100L, now - last) / 1000f;
            last = now;

            boolean on = this.isHoveredOrFocused() && appear > 0.6f;
            hoverT += ((on ? 1f : 0f) - hoverT) * Math.min(1f, dt * 14f);
            if (init && on && !wasOn) {
                Minecraft.getInstance().getSoundManager()
                        .play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.8f, 0.25f));
            }
            wasOn = on;
            init = true;

            float a = Mth.clamp(appear, 0f, 1f);
            if (a <= 0.003f) return;

            int ox = Math.round(hoverT * this.height * 0.2f);             // pequeño empujón a la derecha
            int oy = Math.round((1f - a) * this.height * 0.5f);           // sube al aparecer

            RenderSystem.enableBlend();
            // la textura normal se apaga en la 2ª mitad de la transición para que no se mezcle con la de hover
            g.setColor(1f, 1f, 1f, a * (1f - Math.max(0f, (hoverT - 0.5f) * 2f)));
            g.blit(normal, this.getX() + ox, this.getY() + oy, this.width, this.height,
                    0f, 0f, BTN_TEX_W, BTN_TEX_H, BTN_TEX_W, BTN_TEX_H);
            if (hoverT > 0.01f) {
                g.setColor(1f, 1f, 1f, a * hoverT);
                g.blit(hover, this.getX() + ox, this.getY() + oy, this.width, this.height,
                        0f, 0f, BTN_TEX_W, BTN_TEX_H, BTN_TEX_W, BTN_TEX_H);
            }
            g.setColor(1f, 1f, 1f, 1f);
        }
    }
}
