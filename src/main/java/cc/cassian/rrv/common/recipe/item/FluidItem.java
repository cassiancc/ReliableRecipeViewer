package cc.cassian.rrv.common.recipe.item;

import cc.cassian.rrv.common.ReliableRecipeViewer;
import cc.cassian.rrv.common.config.Configs;
import cc.cassian.rrv.common.extra.FluidStack;
//? fabric {
import net.fabricmc.fabric.api.transfer.v1.client.fluid.FluidVariantRendering;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
//?} else {
/*import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.event.EventHooks;
*///?}
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;


import java.util.ArrayList;
import java.util.function.Consumer;

public class FluidItem extends Item {

    private final Fluid fluid;

    public FluidItem(FluidItemProperties properties) {
        super(properties);

        this.fluid = properties.fluid;
    }

    public Fluid getFluid() {
        return this.fluid;
    }

    @Override
    public Component getName(ItemStack itemStack) {
        //? if fabric {
        return FluidVariantAttributes.getName(FluidStack.fromItemStack(itemStack).toFluidVariant());
        //?} else if neoforge && >=26.4 {
        /*return fluid.getDescription(FluidStack.fromItemStack(itemStack).toLoaderFluidStack());
        *///?} else if neoforge {
        /*return fluid.getFluidType().getDescription(FluidStack.fromItemStack(itemStack).toLoaderFluidStack());
        *///?}
    }

    @Override
    public void appendHoverText(ItemStack itemStack, TooltipContext tooltipContext, TooltipDisplay tooltipDisplay, Consumer<Component> consumer, TooltipFlag tooltipFlag) {
        FluidStack fluidStack = FluidStack.fromItemStack(itemStack);
        ArrayList<Component> tooltip = new ArrayList<>();
        //? fabric {
		FluidVariantRendering.getHandlerOrDefault(getFluid()).appendTooltip(fluidStack.toFluidVariant(), tooltip, tooltipFlag);
        //?} else if <26 {
        /*EventHooks.onFluidTooltip(fluidStack.toLoaderFluidStack(), null, tooltip, tooltipFlag, tooltipContext);
        *///?} else {
        /*EventHooks.onFluidTooltip(fluidStack.toLoaderFluidStack(), tooltipContext.player(), tooltip, tooltipFlag, tooltipContext);
         *///?}
        tooltip.forEach(consumer);
        if (Configs.CLIENT_SETTINGS.isFluidUnitDroplets())
            consumer.accept(Component.translatable("rrv.fluid_droplets.unit", String.format("%,.0f", fluidStack.amount()*81)).withStyle(ChatFormatting.GRAY));
        else
            consumer.accept(Component.translatable("rrv.fluid.unit", String.format("%,.0f", fluidStack.amount())).withStyle(ChatFormatting.GRAY));
    }

    //? neoforge && >=26.4 {
    /*@Override
    public String getCreatorModId(ItemStack itemStack) {
        return fluid.builtInRegistryHolder().key().identifier().getNamespace();
    }
    *///?} else if neoforge {

    /*@Override
    public String getCreatorModId(HolderLookup.Provider registries, ItemStack itemStack) {
        return fluid.builtInRegistryHolder().key().identifier().getNamespace();
    }
    *///?} else if fabric {
    @Override
    public String getCreatorNamespace(ItemStack stack) {
        return fluid.builtInRegistryHolder().key().identifier().getNamespace();
    }
    //?}

    public static class FluidItemProperties extends Properties {

        private Fluid fluid = Fluids.EMPTY;

        public FluidItemProperties fluid(Fluid fluid) {
            this.fluid = fluid;
            return this;
        }

        public FluidItemProperties setItemId(ResourceKey<Item> id) {
            this.setId(id).useBlockDescriptionPrefix();
            return this;
        }

        //? if >=26.4 {
        /*//? fabric {
        /^public FluidItemProperties modelId(Identifier modelId) {
            super.modelId(modelId);
            return this;
        }
        ^///?}
        public static Identifier effectiveModel() {
            return Identifier.fromNamespaceAndPath(ReliableRecipeViewer.MOD_ID, "fluiditem");
        }
        *///?} else {
        public Identifier effectiveModel() {
            return Identifier.fromNamespaceAndPath(ReliableRecipeViewer.MOD_ID, "fluiditem");
        }
        //?}

    }
}
