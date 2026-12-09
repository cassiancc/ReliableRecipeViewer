//? fabric {
package cc.cassian.rrv.fabric.mixin.core.registries;

import cc.cassian.rrv.fabric.FabricEntrypoint;
//? if >26.3 {
/*import net.minecraft.core.registries.BuiltinRegistryBuilder;
*///?} else {
import net.minecraft.core.registries.BuiltInRegistries;
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//? if >26.3 {
/*@Mixin(BuiltinRegistryBuilder.class)
*///?} else {
@Mixin(BuiltInRegistries.class)
//?}
public class MixinBuiltInRegistries {

    //? if >26.3 {
    /*@Inject(method = "bootStrap", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/registries/BuiltinRegistryBuilder;freeze()V"))
    private void injectFluidItems(CallbackInfo ci) {
        FabricEntrypoint.buildFluidItems();
    }
    *///?} else {
    @Inject(method = "bootStrap", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/registries/BuiltInRegistries;createContents()V", shift = At.Shift.AFTER))
    private static void injectFluidItems(CallbackInfo ci) {
        FabricEntrypoint.buildFluidItems();
    }
    //?}
}
//?}
