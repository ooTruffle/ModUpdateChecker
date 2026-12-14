package com.ootruffle.modupdatechecker.mixins;

import com.ootruffle.modupdatechecker.compat.PolyPlusMenuButton;
import java.util.ArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds our button to the row of mod buttons in Poly+'s v1 main menu, which reads
 * {@code available()}. The lobby's "more" dropdown reads it too, through {@code withoutModMenu()};
 * we leave it out of that, since the lobby shows it in its top bar ({@code PolyPlusLobbyBarMixin}).
 */
@Mixin(targets = "org.polyfrost.polyplus.client.gui.ModIntegrationButtons", remap = false)
public abstract class PolyPlusMenuButtonsMixin {

    @Inject(method = "available", at = @At("RETURN"), cancellable = true, remap = false)
    private void modupdatechecker$addButton(CallbackInfoReturnable<List<Object>> cir) {
        final Object button = PolyPlusMenuButton.create();
        if (button == null) return;
        final List<Object> buttons = new ArrayList<>(cir.getReturnValue());
        buttons.add(button);
        cir.setReturnValue(buttons);
    }

    @Inject(method = "withoutModMenu", at = @At("RETURN"), cancellable = true, remap = false)
    private void modupdatechecker$notInDropdown(CallbackInfoReturnable<List<Object>> cir) {
        final List<Object> buttons = new ArrayList<>(cir.getReturnValue());
        if (buttons.removeIf(PolyPlusMenuButton::isOurs)) cir.setReturnValue(buttons);
    }
}
