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
    private static final int BG_W = 1280, BG_H = 720;
    private static final int LOGO_W = 1022, LOGO_H = 543;
    private static final int BTN_TEX_W = 560, BTN_TEX_H = 96;

    // Animación del fondo: fotogramas anim/f_000.png ... ida y vuelta
    private static final int FRAMES = 233;
    private static final double FPS = 15.0;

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
    // Fondo animado (video principal-1.mp4 en JPEG). Poner false para dejar solo background.png fijo
    private static final boolean ANIMATED_BG = true;
    private boolean animFailed = !ANIMATED_BG;
    private CompletableFuture<NativeImage> pending;   // fotograma que se está decodificando en segundo plano
    private int pendingIdx = -1;

    // ---- Animaciones de entrada ----
    private final long openedAt = Util.getMillis();
    private final List<ImageButton> buttons = new ArrayList<>();

    // ---- Estado del servidor ----
    private final ServerData statusData = new ServerData(SERVER_NAME, SERVER_IP, ServerData.Type.OTHER);
    private ServerStatusPinger pinger;
    private boolean statusPingStarted = false;   // false hasta el primer ping
    private boolean statusPingFailed = false;    // el ping no pudo ni iniciarse (DNS, etc.)
    private long lastStatusPing = 0;
    private int statusX, statusY, statusW, statusH;
    private long copiedUntil = 0;
    private int btnBottom;

    // ---- Texturas reescaladas al tamaño exacto en píxeles de la pantalla (nítidas) ----
    private final List<ResourceLocation> fittedLocs = new ArrayList<>();
    private int fitCounter = 0;
    private ResourceLocation logoLoc = LOGO;
    private int logoPxW = LOGO_W, logoPxH = LOGO_H;

    private record Fitted(ResourceLocation loc, int w, int h) {}

    public PermaTitleScreen() {
        super(Component.literal("PermaSafio4"));
    }

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(PermaTitle.MODID, TEX + name);
    }

    private static ResourceLocation frameLoc(int i) {
        return tex(String.format("anim/f_%03d.jpg", i));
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
        releaseFitted();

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

        int lw0 = (int) (bgW * 0.30);
        int lh0 = lw0 * LOGO_H / LOGO_W;
        Fitted lf = fit(LOGO, lw0, lh0, LOGO_W, LOGO_H);
        logoLoc = lf.loc();
        logoPxW = lf.w();
        logoPxH = lf.h();

        addButton(makeBtn(cx - bw / 2, yPlay - bh / 2, bw, bh, "JUGAR", "btn_play",
                b -> this.connectToServer()));
        addButton(makeBtn(cx - bw / 2, yOpt - bh / 2, bw, bh, "OPCIONES", "btn_options",
                b -> this.minecraft.setScreen(new OptionsScreen(this, this.minecraft.options))));
        addButton(makeBtn(cx - bw / 2, yExit - bh / 2, bw, bh, "SALIR", "btn_exit",
                b -> this.minecraft.stop()));

        if (pinger == null) pinger = new ServerStatusPinger();
    }

    private ImageButton makeBtn(int x, int y, int w, int h, String label, String base, Button.OnPress press) {
        Fitted n = fit(tex(base + ".png"), w, h, BTN_TEX_W, BTN_TEX_H);
        Fitted hv = fit(tex(base + "_hover.png"), w, h, BTN_TEX_W, BTN_TEX_H);
        return new ImageButton(x, y, w, h, Component.literal(label), n.loc(), hv.loc(), n.w(), n.h(), press);
    }

    /**
     * Reduce la textura UNA vez al tamaño exacto en píxeles reales con el que se va a dibujar
     * (promediado por área, con alfa premultiplicado) para que se vea nítida y sin halos.
     */
    private Fitted fit(ResourceLocation src, int guiW, int guiH, int srcW, int srcH) {
        double sc = this.minecraft.getWindow().getGuiScale();
        int tw = Math.max(1, (int) Math.round(guiW * sc));
        int th = Math.max(1, (int) Math.round(guiH * sc));
        if (tw >= srcW || th >= srcH) return new Fitted(src, srcW, srcH); // no hay que reducir
        try (InputStream in = this.minecraft.getResourceManager().open(src);
             NativeImage img = NativeImage.read(in)) {
            NativeImage out = downscale(img, tw, th);
            DynamicTexture t = new DynamicTexture(out);
            t.setFilter(true, false);
            ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(PermaTitle.MODID, "dynamic/fit_" + (fitCounter++));
            this.minecraft.getTextureManager().register(loc, t);
            fittedLocs.add(loc);
            return new Fitted(loc, tw, th);
        } catch (Throwable t) {
            return new Fitted(src, srcW, srcH);
        }
    }

    private void releaseFitted() {
        if (this.minecraft != null) {
            for (ResourceLocation l : fittedLocs) {
                try {
                    this.minecraft.getTextureManager().release(l);
                } catch (Throwable ignored) {
                }
            }
        }
        fittedLocs.clear();
        logoLoc = LOGO;
        logoPxW = LOGO_W;
        logoPxH = LOGO_H;
    }

    /** Reducción por área (box filter) en espacio de alfa premultiplicado. */
    private static NativeImage downscale(NativeImage src, int tw, int th) {
        int sw = src.getWidth(), sh = src.getHeight();
        float[] a = new float[sw * sh * 4];
        for (int y = 0; y < sh; y++) {
            for (int x = 0; x < sw; x++) {
                int p = src.getPixelRGBA(x, y); // ABGR
                float al = (p >>> 24) / 255f;
                int o = (y * sw + x) * 4;
                a[o] = (p & 255) / 255f * al;
                a[o + 1] = ((p >> 8) & 255) / 255f * al;
                a[o + 2] = ((p >> 16) & 255) / 255f * al;
                a[o + 3] = al;
            }
        }
        // horizontal: sw -> tw
        float[] h = new float[tw * sh * 4];
        double kx = (double) sw / tw;
        for (int x = 0; x < tw; x++) {
            double s0 = x * kx, s1 = (x + 1) * kx;
            for (int i = (int) Math.floor(s0); i <= (int) Math.ceil(s1) - 1 && i < sw; i++) {
                float w = (float) ((Math.min(i + 1, s1) - Math.max(i, s0)) / kx);
                for (int y = 0; y < sh; y++) {
                    int so = (y * sw + i) * 4, d = (y * tw + x) * 4;
                    h[d] += a[so] * w;
                    h[d + 1] += a[so + 1] * w;
                    h[d + 2] += a[so + 2] * w;
                    h[d + 3] += a[so + 3] * w;
                }
            }
        }
        // vertical: sh -> th
        float[] v = new float[tw * th * 4];
        double ky = (double) sh / th;
        for (int y = 0; y < th; y++) {
            double s0 = y * ky, s1 = (y + 1) * ky;
            for (int i = (int) Math.floor(s0); i <= (int) Math.ceil(s1) - 1 && i < sh; i++) {
                float w = (float) ((Math.min(i + 1, s1) - Math.max(i, s0)) / ky);
                for (int x = 0; x < tw; x++) {
                    int so = (i * tw + x) * 4, d = (y * tw + x) * 4;
                    v[d] += h[so] * w;
                    v[d + 1] += h[so + 1] * w;
                    v[d + 2] += h[so + 2] * w;
                    v[d + 3] += h[so + 3] * w;
                }
            }
        }
        NativeImage out = new NativeImage(tw, th, false);
        for (int y = 0; y < th; y++) {
            for (int x = 0; x < tw; x++) {
                int o = (y * tw + x) * 4;
                float al = Mth.clamp(v[o + 3], 0f, 1f);
                float r = 0, g = 0, b = 0;
                if (al > 0.0001f) {
                    r = Mth.clamp(v[o] / al, 0f, 1f);
                    g = Mth.clamp(v[o + 1] / al, 0f, 1f);
                    b = Mth.clamp(v[o + 2] / al, 0f, 1f);
                }
                int px = ((int) (al * 255f + 0.5f) << 24) | ((int) (b * 255f + 0.5f) << 16)
                        | ((int) (g * 255f + 0.5f) << 8) | (int) (r * 255f + 0.5f);
                out.setPixelRGBA(x, y, px);
            }
        }
        return out;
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
        releaseFitted();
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
        } catch (Throwable ignored) {
        }
        long now = Util.getMillis();
        if (!statusPingStarted || now - lastStatusPing > STATUS_REFRESH_MS) {
            statusPingStarted = true;
            lastStatusPing = now;
            try {
                pinger.pingServer(statusData, () -> {}, () -> {});
                statusPingFailed = false;
            } catch (Throwable t) {
                statusPingFailed = true; // se reintenta en el próximo ciclo
            }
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
        int lw = (int) (bgW * 0.30);
        int lh = lw * LOGO_H / LOGO_W;
        int ly = bgY + (int) (bgH * 0.212) - lh / 2;
        float logoA = progress(elapsed, LOGO_DELAY_MS, LOGO_DUR_MS);
        float bob = (float) Math.sin(now / 1000.0 * 1.3) * bgH * 0.004f;
        float rise = (1f - logoA) * bgH * 0.02f;
        RenderSystem.enableBlend();
        g.pose().pushPose();
        float guiSc = (float) this.minecraft.getWindow().getGuiScale();
        g.pose().translate(0f, Math.round((bob - rise) * guiSc) / guiSc, 0f); // alineado a píxeles reales
        g.setColor(1f, 1f, 1f, logoA);
        g.blit(logoLoc, cx - lw / 2, ly, lw, lh, 0f, 0f, logoPxW, logoPxH, logoPxW, logoPxH);
        g.setColor(1f, 1f, 1f, 1f);
        g.pose().popPose();

        renderServerStatus(g, cx, mouseX, mouseY, progress(elapsed, BTN_DELAY_MS + 3 * BTN_STAGGER_MS, BTN_DUR_MS));

        // Copyright (antes venía incrustado en el video)
        Component credit = Component.literal("Copyright Mojang AB. ¡No distribuir!");
        g.drawString(this.font, credit, this.width - this.font.width(credit) - 2, this.height - 10, 0xFFFFFFFF, true);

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
        ServerData.State st = statusPingFailed ? ServerData.State.UNREACHABLE : statusData.state();
        switch (st) {
            case SUCCESSFUL -> line = Component.literal("● ").withStyle(ChatFormatting.GREEN)
                    .append(Component.literal(statusData.players != null ? statusData.players.online() + "/" + statusData.players.max() : "0").withStyle(ChatFormatting.WHITE))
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
        private final int texW, texH;
        float appear = 0f;      // 0..1, lo fija la pantalla (aparición escalonada)
        private float hoverT = 0f;
        private boolean wasOn = false, init = false;
        private long last = Util.getMillis();

        ImageButton(int x, int y, int w, int h, Component msg,
                    ResourceLocation normal, ResourceLocation hover, int texW, int texH, OnPress onPress) {
            super(x, y, w, h, msg, onPress, DEFAULT_NARRATION);
            this.normal = normal;
            this.hover = hover;
            this.texW = texW;
            this.texH = texH;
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
                    0f, 0f, texW, texH, texW, texH);
            if (hoverT > 0.01f) {
                g.setColor(1f, 1f, 1f, a * hoverT);
                g.blit(hover, this.getX() + ox, this.getY() + oy, this.width, this.height,
                        0f, 0f, texW, texH, texW, texH);
            }
            g.setColor(1f, 1f, 1f, 1f);
        }
    }
}
