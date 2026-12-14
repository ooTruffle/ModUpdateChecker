package com.ootruffle.modupdatechecker.mixins;

import androidx.compose.runtime.Composer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.ootruffle.modupdatechecker.compat.PolyPlusMenuButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Draws the Mod Updates panel over the Poly+ lobby when it is opened from the lobby's top bar. The
 * lobby's root box draws {@code BadModsDialog()} last, over everything else; we draw right after it.
 * The call sits in a Compose lambda whose name has a number in it, so every method is searched.
 */
@Mixin(targets = "org.polyfrost.polyplus.client.gui.lobbyshell.LobbyChromeKt", remap = false)
public abstract class PolyPlusLobbyOverlayMixin {

    @WrapOperation(
            method = "*",
            at = @At(value = "INVOKE", target = "Lorg/polyfrost/polyplus/client/gui/BadModsDialogKt;BadModsDialog", remap = false),
            remap = false)
    private static void modupdatechecker$overlay(Composer composer, int changed, Operation<Void> original) {
        original.call(composer, changed);
        PolyPlusMenuButton.overlay(composer);
    }
}
