package cc.cassian.rrv.common.integration.polymer;

import cc.cassian.rrv.common.integration.polymer.client.ClientPolymerItemUtils;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
//? fabric {
import cc.cassian.rrv.common.integration.polymer.api.ItemViewModifier;
import cc.cassian.rrv.common.integration.polymer.api.ItemViewRemoveModifier;
import eu.pb4.polymer.core.api.client.ClientPolymerItem;
import eu.pb4.polymer.core.api.item.PolymerItemUtils;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
//?}

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class PolymerHelpers {

	public static void polymerFilter(List<ItemStack> list) {
		//? fabric {
		Iterator<ClientPolymerItem> iterator = ClientPolymerItem.REGISTRY.stream().iterator();
		Map<ItemStack, ClientPolymerItem> registry = new Object2ObjectOpenHashMap<>();
		while (iterator.hasNext()) {
			ClientPolymerItem next = iterator.next();
			ItemStack itemStack = next.visualStack();
			if (!ClientPolymerItemUtils.isPolyItem(itemStack)) {
				continue;
			}
			Optional<String> polymerStackId = ClientPolymerItemUtils.getPolymerStackId(itemStack);
			if (polymerStackId.isEmpty()) {
				continue;
			}
			if (BuiltInRegistries.ITEM.getOptional(Identifier.parse(polymerStackId.get())).isPresent()) {
				continue;
			}
			registry.put(itemStack, next);
			list.add(itemStack);
		}
		List<ItemStack> modifierStacks = ItemViewModifier.MODIFIER.invoker().get();
		list.addAll(modifierStacks);
		list.addAll(PolymerIntegration.ITEM_STACKS);

		List<ItemStack> removeItemStacks = ItemViewRemoveModifier.ITEM_STACK_REMOVER.invoker().get();
		removeItemStacks.addAll(PolymerIntegration.REMOVED_ITEM_STACKS);
		Iterator<ItemStack> itemStackIterator = removeItemStacks.iterator();
		while (itemStackIterator.hasNext()) {
			ItemStack next = itemStackIterator.next();
			for (ItemStack stack : list) {
				boolean b = ItemStack.isSameItemSameComponents(next, stack);
				if (b) itemStackIterator.remove();
			}
		}
		//?}
	}

	public static boolean isPolymerServerItem(ItemStack stack) {
		//? fabric {
		return PolymerItemUtils.isPolymerServerItem(stack);
		//?} else {
		/*return false;
		*///?}
	}

	public static ItemStack getRealItemStack(ItemStack stack, RegistryAccess.Frozen registryManager) {
		//? fabric {
		return PolymerItemUtils.getRealItemStack(stack, registryManager);
		 //?} else {
		/*return ItemStack.EMPTY;
		*///?}
	}

	//? fabric {
	public static void addModifiedStack(RegistryFriendlyByteBuf buf, ItemStack stack, List<ItemStack> modifiedStacks, PacketContext ctx) {
		//? if >=26.4 {
		/*HolderGetter.Provider registries = buf.registries();
		if (registries instanceof HolderLookup.Provider registry)
			modifiedStacks.add(PolymerItemUtils.getPolymerItemStack(stack, ctx, registry));
		else modifiedStacks.add(stack);
		*///?} else {
		modifiedStacks.add(PolymerItemUtils.getPolymerItemStack(stack, ctx, buf.registryAccess()));
		//?}
	}
	//?}
}
