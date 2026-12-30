package cc.cassian.rrv.common.integration.controlify;

import cc.cassian.rrv.common.mixin.integration.controlify.KeyboardOverlayScreenAccessor;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public final class ControlifyCompat {
	private ControlifyCompat() {
	}

	/// Returns the screen underneath Controlify's keyboard overlay, or null for any other screen.
	public static @Nullable Screen getKeyboardBackgroundScreen(Screen screen) {
		if (screen instanceof KeyboardOverlayScreenAccessor overlay)
			return overlay.getBackgroundScreen();
		return null;
	}
}
