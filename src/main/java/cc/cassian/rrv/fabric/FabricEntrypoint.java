//? fabric {
package cc.cassian.rrv.fabric;

import cc.cassian.rrv.common.command.RrvCommand;
import cc.cassian.rrv.common.integration.ModCompat;
import cc.cassian.rrv.common.integration.polymer.PolymerIntegration;
import cc.cassian.rrv.common.network.RrvNetworkManager;
import cc.cassian.rrv.common.recipe.ItemViewRecipes;
import cc.cassian.rrv.common.recipe.item.FluidItem;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

import java.util.HashMap;

public class FabricEntrypoint implements ModInitializer {


    @Override
    public void onInitialize() {

        CommandRegistrationCallback.EVENT.register((commandDispatcher, commandBuildContext, commandSelection) -> RrvCommand.register(commandDispatcher));

        FabricUtil.initialize();

        RrvNetworkManager.INSTANCE.registerPayloads();

        if (ModCompat.POLYMER)
            PolymerIntegration.onInitialize();
    }

    //? if >=26.4
    //static boolean initialized = false;
    static HashMap<Fluid, Item> fluidItemMap = new HashMap<>();

    public static void buildFluidItems() {
        //? if >=26.4 {
        /*if (initialized) {
            ItemViewRecipes.INSTANCE.setFluidItemMap(fluidItemMap);
        }
        *///?}

        //Add FluidItems
        BuiltInRegistries.FLUID.forEach(FabricEntrypoint::addFluidToMap);
        //? if <26.4 {
        ItemViewRecipes.INSTANCE.setFluidItemMap(fluidItemMap);
        //?} else {
        /*RegistryEntryAddedCallback.event(BuiltInRegistries.FLUID).register((i, identifier, fluid) -> {
            addFluidToMap(fluid);
        });
        initialized = true;
        *///?}
    }

    private static void addFluidToMap(Fluid fluid) {
        if (fluid == Fluids.EMPTY)
            return;

        if (BuiltInRegistries.ITEM.containsKey(BuiltInRegistries.FLUID.getKey(fluid))){
            fluidItemMap.put(fluid, BuiltInRegistries.ITEM.getValue(BuiltInRegistries.FLUID.getKey(fluid)));
            return;
        }

        if (!fluid.isSource(fluid.defaultFluidState()))
            return;

        Identifier itemLocation = BuiltInRegistries.FLUID.getKey(fluid);
        Item item = Registry.register(
                BuiltInRegistries.ITEM,
                itemLocation,
                new FluidItem(
//                            fluid.defaultFluidState().createLegacyBlock().getBlock(),
                        new FluidItem.FluidItemProperties()
                                .fluid(fluid)
                                .setItemId(ResourceKey.create(Registries.ITEM, itemLocation))
                                //? if >=26.4
                                //.modelId(FluidItem.FluidItemProperties.effectiveModel())
                ));

        fluidItemMap.put(fluid, item);
    }

}
//?}