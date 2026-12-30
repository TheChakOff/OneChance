import io.papermc.paper.event.entity.EntityKnockbackEvent;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/** One main-thread party per attempt. Only players whose run data is ready may participate. */
final class PartySync implements Listener {
    private final Main plugin;
    private final YamlConfiguration state;
    private final NamespacedKey personal;
    private final boolean health, hunger, inventory, knockback;
    private final Set<UUID> ready = new HashSet<>();
    private final Map<UUID, Player> members = new LinkedHashMap<>();
    private double hp;
    private PartyVitals.Food food;
    private ItemStack[] slots;
    private boolean writing, dirty;

    PartySync(Main plugin, YamlConfiguration state) {
        this.plugin = plugin;
        this.state = state;
        personal = new NamespacedKey(plugin, "private_storage");
        var config = plugin.getConfig();
        health = config.getBoolean("shared.health");
        knockback = health && config.getBoolean("shared.knockback", true);
        hunger = config.getBoolean("shared.hunger");
        inventory = config.getBoolean("shared.inventory");
        if (health) hp = state.getDouble("shared.hp", 0);
        else state.set("shared.hp", null);
        if (hunger && state.contains("shared.food"))
            food = new PartyVitals.Food(state.getInt("shared.food"), (float) state.getDouble("shared.saturation"),
                (float) state.getDouble("shared.exhaustion"));
        if (!hunger) clearFood();
        if (inventory && state.contains("shared.storage"))
            slots = decode(Objects.requireNonNull(state.getString("shared.storage")));
        if (health || hunger || inventory) {
            plugin.getServer().getPluginManager().registerEvents(this, plugin);
            Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
        }
    }

    private void clearFood() {
        food = null;
        state.set("shared.food", null);
        state.set("shared.saturation", null);
        state.set("shared.exhaustion", null);
    }

    void newRun() {
        ready.clear();
        members.clear();
        state.set("shared", null);
        hp = 0;
        food = null;
        slots = null;
        dirty = false;
    }

    void clearPersonal(Player p) {
        p.getPersistentDataContainer().remove(personal);
    }

    void beforeReset() {
        if (inventory) syncStorage();
    }

    void ready(Player p, boolean fresh) {
        if (!fresh && (!inventory || !eligible(p))) restore(p);
        if (health || hunger || inventory) ready.add(p.getUniqueId());
        if (eligible(p) && !plugin.isResetting() && ready.contains(p.getUniqueId())) join(p);
    }

    private boolean eligible(Player player) {
        return player.isOnline() && !player.isDead() && plugin.canTrack(player.getWorld())
            && (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE);
    }

    private void join(Player p) {
        if (members.containsKey(p.getUniqueId())) return;
        if (health) {
            if (hp <= 0) hp = p.getHealth();
            p.setHealth(Math.min(hp, plugin.maximumHealth(p)));
        }
        if (hunger) {
            if (food == null) food = readFood(p);
            applyFood(p);
        }
        if (inventory) {
            var data = p.getPersistentDataContainer();
            if (!data.has(personal, PersistentDataType.BYTE_ARRAY))
                data.set(personal, PersistentDataType.BYTE_ARRAY, ItemStack.serializeItemsAsBytes(p.getInventory().getStorageContents()));
            if (slots == null) slots = new ItemStack[36];
            p.getInventory().setStorageContents(copy(slots));
        }
        members.put(p.getUniqueId(), p);
    }

    private void restore(Player p) {
        var data = p.getPersistentDataContainer();
        byte[] saved = data.get(personal, PersistentDataType.BYTE_ARRAY);
        if (saved == null) return;
        p.getInventory().setStorageContents(ItemStack.deserializeItemsFromBytes(saved));
        data.remove(personal);
    }

    void leave(Player p) {
        ready.remove(p.getUniqueId());
        if (!members.containsKey(p.getUniqueId())) return;
        if (!plugin.isResetting() && !plugin.hasFailed()) reconcile();
        members.remove(p.getUniqueId());
        if (inventory) restore(p);
    }

    private void tick() {
        if (plugin.isResetting() || plugin.hasFailed()) return;
        for (var it = members.values().iterator(); it.hasNext();) {
            Player p = it.next();
            if (!eligible(p)) {
                it.remove();
                if (inventory) restore(p);
            }
        }
        reconcile();
        if (plugin.isResetting()) return;
        for (Player p : Bukkit.getOnlinePlayers())
            if (ready.contains(p.getUniqueId()) && eligible(p)) join(p);
    }

    private void reconcile() {
        if (members.isEmpty()) return;
        if (inventory) syncStorage();
        if (!health && !hunger) return;
        var changes = new PartyVitals.Changes();
        double cap = Double.MAX_VALUE;
        Player injured = null;
        for (Player p : members.values()) {
            if (health) {
                double max = plugin.maximumHealth(p);
                cap = Math.min(cap, max);
                double before = Math.min(hp, max);
                if (p.getHealth() < before) injured = p;
                changes.health(before, p.getHealth());
            }
            if (hunger) changes.hunger(food, readFood(p));
        }
        if (health) {
            double next = changes.result(hp, cap);
            if (next <= 0 && injured != null) {
                // Two individually survivable hits can exhaust the pool in one tick.
                injured.setHealth(0);
                return;
            }
            hp = next;
        }
        if (hunger) food = changes.result(food);
        for (Player p : members.values()) {
            if (health && p.getHealth() != hp) p.setHealth(hp);
            if (hunger) applyFood(p);
        }
    }

    private PartyVitals.Food readFood(Player p) {
        return new PartyVitals.Food(p.getFoodLevel(), p.getSaturation(), p.getExhaustion());
    }

    private void applyFood(Player p) {
        if (p.getFoodLevel() != food.level()) p.setFoodLevel(food.level());
        if (p.getSaturation() != food.saturation()) p.setSaturation(food.saturation());
        if (p.getExhaustion() != food.exhaustion()) p.setExhaustion(food.exhaustion());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void push(EntityKnockbackEvent event) {
        if (!knockback || !(event.getEntity() instanceof Player hit) || !active(hit)
                || event.getCause() == EntityKnockbackEvent.Cause.PUSH) return;
        var impulse = event.getKnockback();
        for (Player p : members.values())
            if (!p.getUniqueId().equals(hit.getUniqueId()) && eligible(p)) p.setVelocity(p.getVelocity().add(impulse));
    }

    private boolean active(Player p) {
        return members.containsKey(p.getUniqueId()) && eligible(p);
    }

    private static ItemStack[] copy(ItemStack[] items) {
        return Arrays.stream(items).map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
    }

    private static ItemStack[] decode(String encoded) {
        ItemStack[] items = ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(encoded));
        if (items.length != 36) throw new IllegalStateException("Invalid shared storage length");
        for (int i = 0; i < items.length; i++)
            if (items[i] != null && items[i].getType().isAir()) items[i] = null;
        return items;
    }

    void snapshot() {
        if (health && hp > 0) state.set("shared.hp", hp);
        if (hunger && food != null) {
            state.set("shared.food", food.level());
            state.set("shared.saturation", food.saturation());
            state.set("shared.exhaustion", food.exhaustion());
        }
        if (inventory && dirty) {
            state.set("shared.storage", Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(slots)));
            dirty = false;
        }
    }

    // Compare each slot against the last published value, never copy a stale whole inventory.
    private void syncStorage() {
        if (writing || slots == null || members.isEmpty()) return;
        writing = true;
        try {
            var views = new LinkedHashMap<Player, ItemStack[]>();
            for (Player p : members.values()) views.put(p, p.getInventory().getStorageContents());
            var overflow = new ArrayList<ItemStack>();
            var changed = PartyStorage.merge(slots, views.values(), overflow);
            if (changed.isEmpty()) return;
            dirty = true;
            for (var entry : views.entrySet()) {
                for (int i = changed.nextSetBit(0); i >= 0; i = changed.nextSetBit(i + 1)) {
                    ItemStack next = slots[i];
                    if (!Objects.equals(entry.getValue()[i], next))
                        entry.getKey().getInventory().setItem(i, next == null ? null : next.clone());
                }
            }
            Player first = members.values().iterator().next();
            for (ItemStack extra : overflow) first.getWorld().dropItemNaturally(first.getLocation(), extra);
        } finally {
            writing = false;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void slot(PlayerInventorySlotChangeEvent e) {
        if (inventory && !writing && active(e.getPlayer())) syncStorage();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void click(InventoryClickEvent e) {
        if (inventory && e.getWhoClicked() instanceof Player p && active(p)) syncStorage();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void drag(InventoryDragEvent e) {
        if (inventory && e.getWhoClicked() instanceof Player p && active(p)) syncStorage();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void pickup(EntityPickupItemEvent e) {
        if (inventory && e.getEntity() instanceof Player p && active(p)) syncStorage();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void use(PlayerInteractEvent e) {
        if (inventory && active(e.getPlayer())) syncStorage();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void drop(PlayerDropItemEvent e) {
        if (inventory && active(e.getPlayer())) syncStorage();
    }
}
