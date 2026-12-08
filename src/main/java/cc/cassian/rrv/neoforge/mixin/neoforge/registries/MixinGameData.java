//? neoforge {
/*package cc.cassian.rrv.neoforge.mixin.neoforge.registries;

import cc.cassian.rrv.common.recipe.ItemViewRecipes;
import cc.cassian.rrv.common.recipe.item.FluidItem;
import cc.cassian.rrv.neoforge.NeoForgeEntrypoint;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.Event;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.event.IModBusEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.HashMap;

//? if >=26.4
//@Mixin(NeoForgeEntrypoint.class)
//? if <26.4
@Mixin(net.neoforged.neoforge.registries.GameData.class)
public class MixinGameData {

    //? if <26.4 {

    @Shadow @Final private static Logger LOGGER;

    @WrapOperation(method = "postRegisterEvents", at = @At(value = "INVOKE", target = "Lnet/neoforged/fml/ModLoader;postEventWrapContainerInModOrder(Lnet/neoforged/bus/api/Event;)V"))
    private static <T extends Event & IModBusEvent> void injectFluidItems(T e, Operation<Void> original){
        original.call(e);

        RegisterEvent event = (RegisterEvent) e;
        NeoForgeEntrypoint.registerFluids(event);

    }
    //?}

}
*///?}
