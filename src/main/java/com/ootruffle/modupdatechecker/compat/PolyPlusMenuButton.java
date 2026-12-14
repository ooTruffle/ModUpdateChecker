package com.ootruffle.modupdatechecker.compat;

import androidx.compose.runtime.Composer;
import com.ootruffle.modupdatechecker.Config;
import com.ootruffle.modupdatechecker.UpdateChecker;
import com.ootruffle.modupdatechecker.install.ModRemover;
import com.ootruffle.modupdatechecker.ui.UpdatesOverlay;
import com.ootruffle.modupdatechecker.ui.UpdatesScreen;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

/**
 * The "Mod Updates" button in Poly+'s menus, which replace the title screen our own button lives
 * on: an icon in the v1 main menu's row of mod buttons ({@code PolyPlusMenuButtonsMixin}) and in
 * the lobby's top bar beside Mod Menu's ({@code PolyPlusLobbyBarMixin}). The lobby's opens the panel
 * over the lobby ({@code PolyPlusLobbyOverlayMixin}) instead of on a screen of its own. Poly+'s classes are
 * reached by reflection, so Poly+ is not needed to compile, and only from those mixins, so only
 * when Poly+ is installed.
 */
public final class PolyPlusMenuButton {

    private static final String BUTTON_CLASS = "org.polyfrost.polyplus.client.gui.ModIntegrationButton";
    private static final String LOBBY_CHROME_CLASS = "org.polyfrost.polyplus.client.gui.lobbyshell.LobbyChromeKt";
    /** White line art, which Poly+ tints like its own icons. */
    private static final String ICON = "assets/modupdatechecker/oneconfig_icon.svg";
    /** Group key for the lobby icon, so Compose can tell it apart from its neighbours. */
    private static final int LOBBY_GROUP = 0x4D554342;
    private static final int OVERLAY_GROUP = 0x4D55434F;
    /**
     * {@code NavIconButton}'s parameters after (icon, description, onClick) all take their
     * defaults: modifier, tint, active, tooltip, tooltip placement and frame size.
     */
    private static final int NAV_DEFAULTS = 0b111111000;

    /** Fabric loads every mod with one class loader, so ours can see Poly+'s classes. */
    private static final ClassLoader LOADER = PolyPlusMenuButton.class.getClassLoader();

    private static Constructor<?> constructor;
    private static boolean buttonFailed;
    private static Object button;
    private static String buttonLabel;

    private static Method navIconButton;
    private static boolean lobbyFailed;

    private PolyPlusMenuButton() {}

    /** The v1 menu's button with the current label, or null when it is turned off or Poly+ has changed. */
    public static Object create() {
        if (buttonFailed || !Config.get().showMenuButton) return null;
        final String label = label();
        if (button != null && label.equals(buttonLabel)) return button;
        try {
            if (constructor == null) {
                constructor = Class.forName(BUTTON_CLASS, false, LOADER).getConstructor(
                        String.class, String.class, Function0.class, Function1.class, Function0.class);
            }
            final Function0<Boolean> present = () -> Boolean.TRUE;
            final Function1<Object, Unit> open = parent -> {
                open((GuiScreen) parent);
                return Unit.INSTANCE;
            };
            final Function0<byte[]> logo = () -> null;
            button = constructor.newInstance(ICON, label, present, open, logo);
            buttonLabel = label;
            return button;
        } catch (Throwable t) {
            buttonFailed = true;
            System.err.println("[ModUpdateChecker] Could not add the Mod Updates button to Poly+'s menu: " + t);
            return null;
        }
    }

    /** Whether this is one of our buttons, which the lobby shows in its top bar instead. */
    public static boolean isOurs(Object candidate) {
        return candidate != null && candidate == button;
    }

    /**
     * Draws our icon in the lobby's top bar, styled like the icons around it. Always opens and
     * closes the same group, so the bar's layout stays stable when the button is turned off.
     */
    public static void lobbyIcon(Composer composer) {
        composer.startReplaceGroup(LOBBY_GROUP);
        try {
            if (!lobbyFailed && Config.get().showMenuButton) {
                final Method method = navIconButton();
                if (method != null) {
                    final Function0<Unit> onClick = () -> {
                        UpdatesOverlay.open();
                        return Unit.INSTANCE;
                    };
                    method.invoke(null, ICON, label(), onClick, null, 0L, false, null, null, 0f, composer, 0, NAV_DEFAULTS);
                }
            }
        } catch (Throwable t) {
            lobbyFailed = true;
            System.err.println("[ModUpdateChecker] Could not add the Mod Updates button to Poly+'s lobby: " + t);
        } finally {
            composer.endReplaceGroup();
        }
    }

    /** The panel over the lobby, when its top bar icon opened it. Always the same group, like the icon. */
    public static void overlay(Composer composer) {
        composer.startReplaceGroup(OVERLAY_GROUP);
        try {
            UpdatesOverlay.Host(composer, 0);
        } finally {
            composer.endReplaceGroup();
        }
    }

    /** Poly+'s {@code NavIconButton}, found by shape since Kotlin adds a hash to its name. */
    private static Method navIconButton() throws ClassNotFoundException {
        if (navIconButton != null) return navIconButton;
        for (Method method : Class.forName(LOBBY_CHROME_CLASS, false, LOADER).getMethods()) {
            final Class<?>[] types = method.getParameterTypes();
            if (method.getName().startsWith("NavIconButton") && types.length == 12
                    && types[0] == String.class && types[1] == String.class && types[2] == Function0.class
                    && types[4] == long.class && types[5] == boolean.class && types[8] == float.class
                    && types[9] == Composer.class && types[10] == int.class && types[11] == int.class) {
                navIconButton = method;
                return method;
            }
        }
        lobbyFailed = true;
        System.err.println("[ModUpdateChecker] Poly+'s lobby has no NavIconButton; not adding the Mod Updates button there");
        return null;
    }

    private static void open(GuiScreen parent) {
        Minecraft.getMinecraft().displayGuiScreen(UpdatesScreen.create(parent));
    }

    /** The title screen button's text, without its colours. */
    private static String label() {
        final int problems = ModRemover.problemCount();
        if (problems > 0) return "Mod Problems (" + problems + ")";
        if (UpdateChecker.running()) return "Checking mods...";
        final int updates = UpdateChecker.updateCount();
        return updates > 0 ? "Mod Updates (" + updates + ")" : "Mod Updates";
    }
}
