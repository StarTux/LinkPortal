package com.cavetale.linkportal;

import com.cavetale.core.event.block.PlayerBlockAbilityQuery;
import com.cavetale.core.playercache.PlayerCache;
import com.cavetale.mytems.Mytems;
import com.cavetale.mytems.block.PlacedBlock;
import com.cavetale.mytems.item.linkportal.LinkPortalColor;
import com.cavetale.mytems.item.linkportal.LinkPortalItem;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.format.NamedTextColor.*;

@RequiredArgsConstructor
public final class PortalListener implements Listener {
    private final PortalBlock portalBlock;
    private final PortalTravel travel;

    /**
     * Travel starts when a player enters the portal from outside.
     * Arriving players stand inside a portal and have to leave it first.
     */
    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    private void onPlayerMove(final PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) return;
        final PlacedBlock root = portalBlock.rootAt(event.getTo().getBlock());
        if (root == null || root == portalBlock.rootAt(event.getFrom().getBlock())) return;
        final Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || player.isDead()) return;
        travel.enter(player, root);
    }

    private PlacedBlock clickedPortal(final Entity entity) {
        return entity instanceof Interaction
            ? portalBlock.rootAt(entity.getLocation().getBlock())
            : null;
    }

    /** Sneak and hit to break, so nobody does it by accident. */
    @EventHandler(ignoreCancelled = false, priority = EventPriority.LOW)
    private void onPrePlayerAttackEntity(final PrePlayerAttackEntityEvent event) {
        final PlacedBlock root = clickedPortal(event.getAttacked());
        if (root == null) return;
        event.setCancelled(true);
        final Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (!player.isSneaking()) {
            player.sendActionBar(text("Sneak and hit to break the portal", YELLOW));
            return;
        }
        portalBlock.breakPortal(player, root);
    }

    /** Use a dye to change the color, or anything else to see the owner. */
    @EventHandler(ignoreCancelled = true, priority = EventPriority.LOWEST)
    private void onPlayerInteractEntity(final PlayerInteractEntityEvent event) {
        final PlacedBlock root = clickedPortal(event.getRightClicked());
        if (root == null) return;
        event.setCancelled(true);
        final Player player = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND || player.getGameMode() == GameMode.SPECTATOR) return;
        final ItemStack item = player.getInventory().getItemInMainHand();
        final LinkPortalColor color = dyeOf(item);
        if (color == null) {
            final UUID owner = PortalBlock.getOwner(root);
            final String ownerName = owner != null ? PlayerCache.nameForUuid(owner) : null;
            player.sendActionBar(PortalBlock.describe(PortalBlock.getColor(root), ownerName != null ? ownerName : "Somebody"));
            return;
        }
        if (color == PortalBlock.getColor(root)) return;
        if (!PlayerBlockAbilityQuery.Action.BUILD.query(player, root.block())) {
            player.sendActionBar(text("You cannot dye this portal", RED));
            return;
        }
        portalBlock.setColor(root, color);
        if (player.getGameMode() != GameMode.CREATIVE) item.subtract(1);
        player.getWorld().playSound(PortalBlock.center(root.block()), Sound.ITEM_DYE_USE, SoundCategory.BLOCKS, 1f, 1f);
    }

    /** Return the color of a dye, or null. Some Mytems are dyes in disguise. */
    private static LinkPortalColor dyeOf(final ItemStack item) {
        return item != null && !item.isEmpty() && Mytems.forItem(item) == null
            ? LinkPortalColor.ofDye(item.getType())
            : null;
    }

    /** Craft one portal with one dye. Mytems clears the result of all recipes with Mytems earlier. */
    @EventHandler(ignoreCancelled = true, priority = EventPriority.NORMAL)
    private void onPrepareItemCraft(final PrepareItemCraftEvent event) {
        ItemStack portal = null;
        LinkPortalColor color = null;
        for (final ItemStack item : event.getInventory().getMatrix()) {
            if (item == null || item.isEmpty()) continue;
            if (portal == null && Mytems.LINK_PORTAL.isItem(item)) {
                portal = item;
                continue;
            }
            if (color != null) return;
            color = dyeOf(item);
            if (color == null) return;
        }
        if (portal == null || color == null || color == LinkPortalItem.getColor(portal)) return;
        event.getInventory().setResult(LinkPortalItem.createItemStack(color));
    }
}
