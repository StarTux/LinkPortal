package com.cavetale.linkportal;

import com.cavetale.mytems.Mytems;
import com.cavetale.mytems.item.linkportal.LinkPortalItem;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** The portal item while this plugin is enabled. */
public final class PlaceableLinkPortal extends LinkPortalItem {
    private final LinkPortalPlugin plugin;

    public PlaceableLinkPortal(final Mytems key, final LinkPortalPlugin plugin) {
        super(key);
        this.plugin = plugin;
    }

    @Override
    public void onPlayerRightClick(final PlayerInteractEvent event, final Player player, final ItemStack item) {
        if (event.useItemInHand() == Event.Result.DENY || !event.hasBlock()) return;
        event.setCancelled(true);
        final Block clicked = event.getClickedBlock();
        final BlockFace face = event.getBlockFace();
        final EquipmentSlot hand = event.getHand();
        Bukkit.getScheduler().runTask(plugin, () -> {
                final ItemStack held = player.getInventory().getItem(hand);
                if (!player.isOnline() || !item.equals(held)) return;
                if (!plugin.getPortalBlock().place(player, clicked, face, held, getColor(held))) return;
                if (player.getGameMode() != GameMode.CREATIVE) held.subtract(1);
            });
    }
}
