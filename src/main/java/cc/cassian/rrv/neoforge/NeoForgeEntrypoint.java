//? neoforge {
/*package cc.cassian.rrv.neoforge;

import cc.cassian.rrv.api.ReliableRecipeViewerPlugin;
import cc.cassian.rrv.common.ReliableRecipeViewer;
import cc.cassian.rrv.common.command.RrvCommand;
import cc.cassian.rrv.common.integration.ModCompat;
import cc.cassian.rrv.common.network.RrvNetworkManager;
import cc.cassian.rrv.common.recipe.ItemViewRecipes;
import cc.cassian.rrv.common.recipe.item.FluidItem;
import cc.cassian.rrv.common.recipe.util.RrvUtil;
//? >26
import cc.cassian.rrv.fabric.FabricUtil;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.ModifyRegistriesEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.registries.callback.AddCallback;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Optional;

@Mod(ReliableRecipeViewer.MOD_ID)
@EventBusSubscriber
public class NeoForgeEntrypoint {

    public static final ArrayList<RecipeType<?>> SYNCHRONIZED_RECIPES = new ArrayList<>();

    public NeoForgeEntrypoint(IEventBus eventBus) {
    }

    @SubscribeEvent
    private static void setupIntegrations(FMLCommonSetupEvent event) {
        ReliableRecipeViewer.LOGGER.info("RRV: Scanning for integrations...");
        ModList.get().getMods().forEach(modInfo -> {
            Optional<String> optional = modInfo.getConfig().getConfigElement("rrv");
            if (optional.isPresent()) {
                try {
                    Class<?> clazz = Class.forName(optional.get());
                    ReliableRecipeViewerPlugin integration = ((ReliableRecipeViewerPlugin) clazz.getConstructor().newInstance());
                    RrvUtil.initializeEntrypoint(modInfo.getModId(), integration);
				} catch (Exception ignored) {}
            }
        });
        if (ModCompat.LAUNCHPAD && ModCompat.FABRIC_RECIPE_API) {
            ReliableRecipeViewer.LOGGER.info("Initializing RRV integration for Fabric mods through Launchpad.");
            FabricUtil.initialize();
        }
    }

    @SubscribeEvent
    public static void onCommandRegistry(RegisterCommandsEvent event) {
        RrvCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        RrvNetworkManager.INSTANCE.registerPayloads(event);
    }

    @SubscribeEvent
    public static void sendRecipes(OnDatapackSyncEvent event) {
        SYNCHRONIZED_RECIPES.forEach(event::sendRecipes);
    }

    //? if >=26.4
    //@SubscribeEvent(priority = EventPriority.LOWEST)
    public static void registerFluids(RegisterEvent event) {
        if(!event.getRegistryKey().identifier().equals(Registries.ITEM.identifier()))
            return;

        HashMap<Fluid, Item> fluidItemMap = new HashMap<>();

        BuiltInRegistries.FLUID.forEach(fluid -> {

            if (fluid == Fluids.EMPTY || !fluid.isSource(fluid.defaultFluidState()))
                return;

            Identifier fluidLocation = BuiltInRegistries.FLUID.getKey(fluid);

            if(event.getRegistry().containsKey(fluidLocation)){
                fluidItemMap.put(fluid, (Item) event.getRegistry().getValue(fluidLocation));
                return;
            }

            event.register(Registries.ITEM, itemRegisterHelper -> {
                itemRegisterHelper.register(fluidLocation, new FluidItem(fluid.defaultFluidState().createLegacyBlock().getBlock(),
                        new FluidItem.FluidItemProperties()
                                .fluid(fluid)
                                .setItemId(ResourceKey.create(Registries.ITEM, fluidLocation))
                ));
            });
        });

        ItemViewRecipes.INSTANCE.setFluidItemMap(fluidItemMap);
    }

	//? if >=26.4 {
    /^@SubscribeEvent
    public static void modifyComponents(ModifyDefaultComponentsEvent event) {
        event.modifyMatching((item, dataComponentGetter)->item instanceof FluidItem, (components, context, item) -> {
            components.set(DataComponents.ITEM_MODEL, FluidItem.FluidItemProperties.effectiveModel());
        });
    }
	^///?}
}
*///?}