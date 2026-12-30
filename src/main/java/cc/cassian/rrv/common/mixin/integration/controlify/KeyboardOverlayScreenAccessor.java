package cc.cassian.rrv.common.mixin.integration.controlify;

import dev.isxander.controlify.impl.gui.keyboard.KeyboardOverlayScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(KeyboardOverlayScreen.class)
public interface KeyboardOverlayScreenAccessor {
	@Accessor
	Screen getBackgroundScreen();
}
