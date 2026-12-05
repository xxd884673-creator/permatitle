package com.navithlabs.permatitle.mixin;

import com.navithlabs.permatitle.PermaTitleScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    /**
     * Cambia la pantalla de título vanilla por la de PermaSafio4.
     * También reemplaza la lista de multijugador: al salir de un servidor (o ser expulsado)
     * Minecraft abre esa lista, y aquí se manda directo a la pantalla de PermaSafio4.
     */
    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen permatitle$replaceScreen(Screen screen) {
        if (screen != null) {
            Class<?> c = screen.getClass();
            if (c == TitleScreen.class || c == JoinMultiplayerScreen.class) {
                return new PermaTitleScreen();
            }
        }
        return screen;
    }
}
