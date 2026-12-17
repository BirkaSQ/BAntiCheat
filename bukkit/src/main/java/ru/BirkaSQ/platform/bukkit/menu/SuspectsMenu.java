package ru.BirkaSQ.platform.bukkit.menu;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.parser.standard.IntegerParser;
import org.incendo.cloud.parser.standard.StringParser;
import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.command.BuildableCommand;
import ru.BirkaSQ.manager.SuspectTracker.Suspect;
import ru.BirkaSQ.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ru.BirkaSQ.platform.api.sender.Sender;
import ru.BirkaSQ.platform.bukkit.GrimACBukkitLoaderPlugin;
import ru.BirkaSQ.platform.bukkit.entity.BukkitGrimEntity;
import ru.BirkaSQ.utils.anticheat.AdminMessageFormatter;
import ru.BirkaSQ.utils.anticheat.DesignText;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

public final class SuspectsMenu implements Listener, BuildableCommand {
    private static final String PERMISSION = "banticheat.suspects";
    private static final String MENU_PERMISSION = "banticheat.menu";
    private static final String HISTORY_PERMISSION = "banticheat.history";
    private static final int[] CONTENT = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
    private static final int PREVIOUS = 38;
    private static final int BACK = 40;
    private static final int NEXT = 42;

    private final GrimACBukkitLoaderPlugin plugin;

    public SuspectsMenu(GrimACBukkitLoaderPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void register(CommandManager<Sender> manager, CloudPlatformCommandArguments arguments) {
        manager.command(manager.commandBuilder("banticheat", "bac").literal("menu")
                .permission(MENU_PERMISSION)
                .handler(context -> openFor(context.sender(), this::openDashboard)));
        manager.command(manager.commandBuilder("banticheat", "bac").literal("suspects")
                .permission(PERMISSION)
                .flag(manager.flagBuilder("player").withComponent(StringParser.stringParser()))
                .flag(manager.flagBuilder("check").withComponent(StringParser.stringParser()))
                .flag(manager.flagBuilder("minutes").withComponent(IntegerParser.integerParser(1)))
                .handler(context -> {
                    String player = context.flags().get("player");
                    String check = context.flags().get("check");
                    Integer minutes = context.flags().get("minutes");
                    Filter filter = new Filter(player, check, minutes);
                    openFor(context.sender(), viewer -> openPage(viewer, 0, filter));
                }));
    }

    private void openFor(Sender sender, Consumer<Player> action) {
        if (!(plugin.getBukkitSenderFactory().reverse(sender) instanceof Player player)) {
            sender.sendMessage(text("player-only"));
            return;
        }
        runFor(player, () -> action.accept(player));
    }

    private void openDashboard(Player player) {
        if (!player.hasPermission(MENU_PERMISSION)) return;
        MenuPage view = new MenuPage(MENU_PERMISSION, text("title"));
        if (player.hasPermission(PERMISSION)) {
            view.button(11, item(Material.NAME_TAG, text("suspects"), lore("action")),
                    viewer -> openPage(viewer, 0, Filter.ALL));
            view.button(12, item(Material.COMPASS, text("recent"), lore("action")),
                    viewer -> openPage(viewer, 0, new Filter(null, null, 60)));
        }
        addCommand(view, player, 13, Material.BOOK, "status", "banticheat.status", "status");
        addCommand(view, player, 15, Material.PAPER, "alerts-all", "banticheat.alerts", "alerts all");
        addCommand(view, player, 16, Material.BARRIER, "alerts-off", "banticheat.alerts", "alerts off");
        view.button(BACK, backItem("close", List.of()), Player::closeInventory);
        player.openInventory(view.getInventory());
    }

    private void openPage(Player player, int requestedPage, Filter filter) {
        if (!player.hasPermission(PERMISSION)) return;
        Instant earliest = filter.minutes() == null ? Instant.MIN : Instant.now().minusSeconds(filter.minutes() * 60L);
        List<Suspect> suspects = GrimAPI.INSTANCE.getSuspectTracker().snapshot().stream()
                .filter(suspect -> matches(suspect.name(), filter.player())
                        && matches(suspect.lastCheck(), filter.check()) && !suspect.lastFlag().isBefore(earliest))
                .toList();
        int pages = Math.max(1, (suspects.size() + CONTENT.length - 1) / CONTENT.length);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        int start = page * CONTENT.length;
        List<Suspect> entries = suspects.subList(start, Math.min(start + CONTENT.length, suspects.size()));
        MenuPage view = new MenuPage(PERMISSION, text("suspects-title", "page", page + 1, "pages", pages));

        if (entries.isEmpty()) view.getInventory().setItem(22, item(Material.PAPER, text("empty"), List.of()));

        for (int i = 0; i < entries.size(); i++) {
            Suspect suspect = entries.get(i);
            view.button(CONTENT[i], playerItem(suspect, true), viewer -> openSuspect(viewer, suspect, page, filter));
        }

        if (page > 0) view.button(PREVIOUS, item(Material.PAINTING, text("previous"), List.of()),
                viewer -> openPage(viewer, page - 1, filter));
        if (page + 1 < pages) view.button(NEXT, item(Material.PAINTING, text("next"), List.of()),
                viewer -> openPage(viewer, page + 1, filter));
        boolean back = player.hasPermission(MENU_PERMISSION);
        view.button(BACK, backItem(back ? "back" : "close",
                        lore("page", "page", page + 1, "pages", pages, "total", suspects.size())),
                viewer -> {
                    if (viewer.hasPermission(MENU_PERMISSION)) openDashboard(viewer);
                    else viewer.closeInventory();
                });
        view.refresh = viewer -> openPage(viewer, page, filter);
        player.openInventory(view.getInventory());
    }

    private void openSuspect(Player player, Suspect suspect, int page, Filter filter) {
        MenuPage view = new MenuPage(PERMISSION, text("player-title"));
        String uuid = suspect.uuid().toString();
        view.getInventory().setItem(13, playerItem(suspect, false));
        addCommand(view, player, 19, Material.PAPER, "inspect", "banticheat.inspect", "inspect " + uuid);
        addCommand(view, player, 21, Material.BOOK, "history", HISTORY_PERMISSION, "history player " + uuid);
        if (player.hasPermission("banticheat.alerts")) {
            addCommand(view, player, 23, Material.COMPASS, "watch", "banticheat.watch", "watch " + uuid);
        }
        Player target = Bukkit.getPlayer(suspect.uuid());
        if (target != null && !player.getUniqueId().equals(suspect.uuid()) && target.getName().matches("[A-Za-z0-9_]{1,16}")) {
            addCommand(view, player, 25, Material.ENDER_PEARL, "spectate", "banticheat.spectate", "spectate " + target.getName());
        }
        view.button(BACK, backItem("back", List.of()), viewer -> openPage(viewer, page, filter));
        player.openInventory(view.getInventory());
    }

    private static void addCommand(MenuPage view, Player player, int slot, Material material,
                                   String label, String permission, String command) {
        if (!player.hasPermission(permission)) return;
        view.button(slot, item(material, text(label), lore("action")), viewer -> {
            if (viewer.hasPermission(permission)) {
                viewer.closeInventory();
                viewer.performCommand("banticheat " + command);
            } else {
                sound(viewer, "deny");
            }
        });
    }

    private static ItemStack playerItem(Suspect suspect, boolean clickable) {
        List<String> card = new ArrayList<>(lore("card", "count", suspect.flags(), "check", suspect.lastCheck(),
                "date", AdminMessageFormatter.formatDate(suspect.lastFlag())));
        if (clickable) {
            card.add("");
            card.add(text("view-player"));
        }
        Material head = Material.matchMaterial("PLAYER_HEAD");
        ItemStack stack = item(head == null ? Material.NAME_TAG : head, text("player-name", "player", suspect.name()), card);
        Player online = Bukkit.getPlayer(suspect.uuid());
        if (online != null && stack.getItemMeta() instanceof SkullMeta meta) {
            meta.setOwningPlayer(online);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static ItemStack backItem(String key, List<String> lore) {
        String name = text(key);
        Material head = Material.matchMaterial("PLAYER_HEAD");
        if (head != null) {
            try {
                ItemStack stack = item(head, name, lore);
                if (stack.getItemMeta() instanceof SkullMeta meta) {
                    var profile = Bukkit.createPlayerProfile(UUID.fromString("0570b4b1-1198-4262-80e9-a2e89ee80ade"));
                    var textures = profile.getTextures();
                    textures.setSkin(URI.create("https://textures.minecraft.net/texture/"
                            + "3ed1aba73f639f4bc42bd48196c715197be2712c3b962c97ebf9e9ed8efa025").toURL());
                    profile.setTextures(textures);
                    meta.setOwnerProfile(profile);
                    stack.setItemMeta(meta);
                    return stack;
                }
            } catch (Exception | LinkageError ignored) {
                // Older Bukkit versions can still display the arrow.
            }
        }
        return item(Material.ARROW, name, lore);
    }

    private static boolean matches(String value, String filter) {
        return filter == null || value.toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof MenuPage view)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !player.hasPermission(view.permission)) return;
        int slot = event.getRawSlot();
        boolean refreshing = slot == BACK && event.getClick() == ClickType.RIGHT;
        Consumer<Player> action = refreshing ? view.refresh : event.getClick() == ClickType.LEFT ? view.actions.get(slot) : null;
        if (action == null) return;

        runFor(player, () -> {
            if (player.getOpenInventory().getTopInventory().getHolder() == view && player.hasPermission(view.permission)) {
                sound(player, slot == BACK && !refreshing ? "back" : "select");
                action.accept(player);
            }
        });
    }

    private static void sound(Player player, String key) {
        String sound = text("sounds." + key).trim();
        if (!sound.isEmpty()) player.playSound(player.getLocation(), sound, 1.0F, 1.0F);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof MenuPage) {
            event.setCancelled(true);
        }
    }

    private void runFor(Player player, Runnable task) {
        GrimAPI api = GrimAPI.INSTANCE;
        api.getScheduler().getEntityScheduler().run(new BukkitGrimEntity(player), api.getGrimPlugin(), () -> {
            if (player.isOnline()) task.run();
        }, null);
    }

    private static String text(String key, Object... values) {
        return AdminMessageFormatter.design("menu." + key, values);
    }

    private static List<String> lore(String key, Object... values) {
        return AdminMessageFormatter.designLines("menu." + key, values);
    }

    private static ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static ItemStack pane(String color, short legacyData) {
        Material material = Material.matchMaterial(color + "_STAINED_GLASS_PANE");
        if (material == null) material = Material.matchMaterial("STAINED_GLASS_PANE");
        if (material == null) return item(Material.GLASS_PANE, " ", List.of());
        ItemStack stack = item(material, " ", List.of());
        if (material.name().equals("STAINED_GLASS_PANE")) stack.setDurability(legacyData);
        return stack;
    }

    private record Filter(String player, String check, Integer minutes) {
        private static final Filter ALL = new Filter(null, null, null);
    }

    private static final class MenuPage implements InventoryHolder {
        private final String permission;
        private final Inventory inventory;
        private final Map<Integer, Consumer<Player>> actions = new HashMap<>();

        private Consumer<Player> refresh;

        private MenuPage(String permission, String title) {
            this.permission = permission;
            this.inventory = Bukkit.createInventory(this, 45, DesignText.title(title));
            fill(pane("BLACK", (short) 15), 1, 2, 3, 4, 5, 6, 7, 37, 38, 39, 40, 41, 42, 43);
            fill(pane("GRAY", (short) 7), 0, 8, 36, 44);
            fill(pane("ORANGE", (short) 1), 9, 17, 18, 26, 27, 35);
        }

        private void fill(ItemStack pane, int... slots) {
            for (int slot : slots) inventory.setItem(slot, pane);
        }

        private void button(int slot, ItemStack item, Consumer<Player> action) {
            inventory.setItem(slot, item);
            actions.put(slot, action);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
