package com.ootruffle.modupdatechecker.mixins;

import androidx.compose.runtime.Composer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.ootruffle.modupdatechecker.compat.PolyPlusMenuButton;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Puts our icon in the Poly+ lobby's top bar, right after Mod Menu's ({@code ModMenuSlot}), in the
 * row {@code ProfileCluster} draws. Wrapping that call keeps our icon in the same place in the
 * composition every time the row is drawn.
 */
@Mixin(targets = "org.polyfrost.polyplus.client.gui.lobbyshell.LobbyChromeKt", remap = false)
public abstract class PolyPlusLobbyBarMixin {

    @WrapOperation(
            method = "ProfileCluster",
            at = @At(value = "INVOKE", target = "Lorg/polyfrost/polyplus/client/gui/lobbyshell/LobbyChromeKt;ModMenuSlot", remap = false),
            remap = false)
    private static void modupdatechecker$afterModMenu(GuiScreen screen, Composer composer, int changed, Operation<Void> original) {
        original.call(screen, composer, changed);
        PolyPlusMenuButton.lobbyIcon(composer);
    }
}
