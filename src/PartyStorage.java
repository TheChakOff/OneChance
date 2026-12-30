import org.bukkit.inventory.ItemStack;

import java.util.*;

/** Merge changes against the last common snapshot, including pickups in the same tick. */
final class PartyStorage {
    static BitSet merge(ItemStack[] slots, Collection<ItemStack[]> views, List<ItemStack> overflow) {
        var changed = new BitSet(slots.length);
        var pending = new ArrayList<ItemStack>();
        for (int i = 0; i < slots.length; i++) {
            ItemStack old = slots[i], replacement = null;
            int amount = old == null ? 0 : old.getAmount();
            for (var view : views) {
                var item = view[i];
                if (Objects.equals(old, item)) continue;
                changed.set(i);
                if (old != null && old.isSimilar(item)) {
                    amount += item.getAmount() - old.getAmount();
                } else {
                    if (old != null) amount -= old.getAmount();
                    if (item == null) continue;
                    if (replacement == null) replacement = item.clone();
                    else pending.add(item.clone());
                }
            }
            if (!changed.get(i)) continue;
            slots[i] = replacement;
            if (amount > 0) {
                var remaining = old.clone();
                remaining.setAmount(amount);
                if (replacement == null) {
                    slots[i] = remaining;
                    if (amount > remaining.getMaxStackSize()) {
                        pending.add(remaining.asQuantity(amount - remaining.getMaxStackSize()));
                        remaining.setAmount(remaining.getMaxStackSize());
                    }
                } else pending.add(remaining);
            }
        }
        for (var item : pending) {
            for (int i = 0; i < slots.length && item.getAmount() > 0; i++) {
                if (slots[i] != null && !slots[i].isSimilar(item)) continue;
                int count = slots[i] == null ? 0 : slots[i].getAmount();
                int moved = Math.min(item.getAmount(), item.getMaxStackSize() - count);
                if (moved <= 0) continue;
                slots[i] = item.asQuantity(count + moved);
                item.setAmount(item.getAmount() - moved);
                changed.set(i);
            }
            if (item.getAmount() > 0) overflow.add(item);
        }
        return changed;
    }

    private PartyStorage() {}
}
