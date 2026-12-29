package com.cavetale.linkportal;

import com.cavetale.core.event.block.PlayerBlockAbilityQuery;
import com.cavetale.core.event.block.PlayerBreakBlockEvent;
import com.cavetale.core.event.block.PlayerChangeBlockEvent;
import com.cavetale.core.playercache.PlayerCache;
import com.cavetale.mytems.block.BlockBehavior;
import com.cavetale.mytems.block.BlockPlacements;
import com.cavetale.mytems.block.BlockRenderers;
import com.cavetale.mytems.block.BlockType;
import com.cavetale.mytems.block.PlacedBlock;
import com.cavetale.mytems.item.linkportal.LinkPortalColor;
import com.cavetale.mytems.item.linkportal.LinkPortalItem;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockSupport;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.RayTraceResult;
import static com.cavetale.mytems.block.BlockRegistry.blockRegistry;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/**
 * The portal in the world. The bottom block is the root, the top block
 * is a part of it. Both are light blocks, which players can walk
 * through but never target. An interaction entity takes their clicks.
 *
 * The block tag is the authority on owner and color. The database row
 * can be restored from it.
 */
public final class PortalBlock implements BlockBehavior.Rendered {
    /** The owner of admin portals, which belong to the server. */
    public static final UUID ADMIN_OWNER = new UUID(0L, 0L);
    private static final String ID = "link_portal";
    private static final NamespacedKey OWNER = NamespacedKey.fromString("linkportal:owner");
    private static final NamespacedKey COLOR = NamespacedKey.fromString("linkportal:color");
    /** The face of the wall. Portals on the floor lack it. */
    private static final NamespacedKey FACE = NamespacedKey.fromString("linkportal:face");
    private static final int LIGHT_LEVEL = 11;
    private static final double SIGHT_DISTANCE = 8.0;
    /** Between wall and portal. Paintings use the same distance. */
    private static final double WALL_GAP = 1.0 / 32.0;
    private final PortalRings rings;
    private final BlockType blockType;

    public PortalBlock(final Plugin plugin, final PortalRings rings) {
        this.rings = rings;
        this.blockType = blockRegistry().register(plugin, ID, this, BlockType.EditPolicy.PROTECT);
    }

    /** Return the bottom of the portal which occupies this block, or null. */
    public PlacedBlock rootAt(final Block block) {
        final PlacedBlock placement = PlacedBlock.at(block);
        if (placement == null || placement.type() != blockType) return null;
        final Block root = placement.root();
        return root != null ? PlacedBlock.at(root) : null;
    }

    /** Return the bottom of the portal which this entity takes clicks for, or null. */
    public PlacedBlock rootOf(final Entity entity) {
        return entity instanceof Interaction
            ? rootAt(entity.getLocation().getBlock())
            : null;
    }

    /** Return the bottom of the portal a player looks at, or null. */
    public PlacedBlock rootInSight(final Player player) {
        final Location eye = player.getEyeLocation();
        final RayTraceResult result = player.getWorld().rayTrace(
            eye,
            eye.getDirection(),
            SIGHT_DISTANCE,
            FluidCollisionMode.NEVER,
            true,
            0.0,
            entity -> rootOf(entity) != null
        );
        return result != null ? rootOf(result.getHitEntity()) : null;
    }

    public static UUID getOwner(final PlacedBlock root) {
        final String value = root.getTag().get(OWNER, PersistentDataType.STRING);
        if (value == null) return null;
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException iae) {
            return null;
        }
    }

    public static LinkPortalColor getColor(final PlacedBlock root) {
        final LinkPortalColor color = LinkPortalColor.forName(root.getTag().get(COLOR, PersistentDataType.STRING));
        return color != null ? color : LinkPortalColor.DEFAULT;
    }

    /** Return the direction a wall portal faces, or null on the floor. */
    public static BlockFace getFace(final PlacedBlock root) {
        final String value = root.getTag().get(FACE, PersistentDataType.STRING);
        return value != null ? BlockFace.valueOf(value) : null;
    }

    // --- Placement

    /**
     * Place a portal against the clicked block. Tell the player if
     * there is a reason why it does not fit.
     *
     * @return true on success
     */
    public boolean place(final Player player, final Block clicked, final BlockFace clickedFace,
                         final ItemStack item, final LinkPortalColor color) {
        final BlockFace face = clickedFace.isCartesian() && clickedFace.getModY() == 0 ? clickedFace : null;
        if (clickedFace == BlockFace.DOWN) return deny(player, "Place it on the floor or a wall");
        final Block bottom = findBottom(clicked, clickedFace);
        final Block top = bottom.getRelative(BlockFace.UP);
        if (bottom.getY() <= bottom.getWorld().getMinHeight() || top.getY() >= bottom.getWorld().getMaxHeight()) {
            return deny(player, "Portals cannot go here");
        }
        if (!isFree(bottom) || !isFree(top)) return deny(player, "Portals need 2 blocks of space");
        if (!isSolid(bottom.getRelative(BlockFace.DOWN))) return deny(player, "Portals need solid ground");
        if (face != null && !(isWall(bottom, face) && isWall(top, face))) {
            return deny(player, "Portals need a wall 2 blocks tall");
        }
        if (!bottom.getChunk().isEntitiesLoaded()) return false;
        for (final Block block : List.of(bottom, top)) {
            if (!PlayerBlockAbilityQuery.Action.BUILD.query(player, block)) return deny(player, "You cannot build here");
        }
        final Levelled light = (Levelled) Material.LIGHT.createBlockData();
        light.setLevel(LIGHT_LEVEL);
        for (final Block block : List.of(bottom, top)) {
            new PlayerChangeBlockEvent(player, block, light, item).callEvent();
            block.setBlockData(light, false);
        }
        final BlockPlacements placements = blockRegistry().getPlacements();
        placements.place(bottom, blockType);
        placements.editTag(bottom, tag -> {
                tag.set(OWNER, PersistentDataType.STRING, player.getUniqueId().toString());
                tag.set(COLOR, PersistentDataType.STRING, color.name());
                if (face != null) tag.set(FACE, PersistentDataType.STRING, face.name());
                return true;
            });
        placements.place(top, bottom, blockType);
        refresh(PlacedBlock.at(bottom));
        rings.append(bottom, player.getUniqueId(), color);
        bottom.getWorld().playSound(center(bottom), Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.BLOCKS, 0.6f, 1.6f);
        return true;
    }

    private static boolean deny(final Player player, final String reason) {
        player.sendActionBar(text(reason, RED));
        return false;
    }

    /** Clicking the upper half of a doorway sized wall is fine, too. */
    private static Block findBottom(final Block clicked, final BlockFace face) {
        if (face == BlockFace.UP) return isFree(clicked) ? clicked : clicked.getRelative(face);
        final Block block = clicked.getRelative(face);
        final Block below = block.getRelative(BlockFace.DOWN);
        return !isSolid(below) && isSolid(below.getRelative(BlockFace.DOWN)) ? below : block;
    }

    private static boolean isFree(final Block block) {
        if (blockRegistry().getPlacements().isMarked(block)) return false;
        return block.isEmpty() || (block.isReplaceable() && !block.isLiquid());
    }

    private static boolean isSolid(final Block block) {
        return !block.isPassable();
    }

    private static boolean isWall(final Block block, final BlockFace face) {
        return block.getRelative(face.getOppositeFace()).getBlockData().isFaceSturdy(face, BlockSupport.FULL);
    }

    // --- Changes

    /** Give the portal another color, which moves it to another ring. */
    public void setColor(final PlacedBlock root, final LinkPortalColor color) {
        root.editTag(tag -> {
                tag.set(COLOR, PersistentDataType.STRING, color.name());
                return true;
            });
        refresh(root);
        move(root);
    }

    /** Give the portal another owner, which moves it to another ring. */
    public void setOwner(final PlacedBlock root, final UUID owner) {
        root.editTag(tag -> {
                tag.set(OWNER, PersistentDataType.STRING, owner.toString());
                return true;
            });
        move(root);
    }

    private void move(final PlacedBlock root) {
        final UUID owner = getOwner(root);
        if (owner != null) rings.move(root.block(), owner, getColor(root));
    }

    /** Save the portal at the end of its ring. */
    public void append(final PlacedBlock root) {
        final UUID owner = getOwner(root);
        if (owner != null) rings.append(root.block(), owner, getColor(root));
    }

    public void breakPortal(final Player player, final PlacedBlock root) {
        final Block bottom = root.block();
        final Block top = bottom.getRelative(BlockFace.UP);
        if (PlacedBlock.at(bottom) != root) return;
        for (final Block block : List.of(bottom, top)) {
            if (!PlayerBlockAbilityQuery.Action.BUILD.query(player, block)) {
                deny(player, "You cannot break this portal");
                return;
            }
        }
        final LinkPortalColor color = getColor(root);
        final BlockPlacements placements = blockRegistry().getPlacements();
        findDisplays(root).forEach(Display::remove);
        findInteractions(root).forEach(Interaction::remove);
        for (final Block block : List.of(top, bottom)) {
            new PlayerBreakBlockEvent(player, block).callEvent();
            placements.remove(block, blockType);
            if (block.getType() == Material.LIGHT) block.setType(Material.AIR, false);
        }
        final Location location = center(bottom);
        if (player.getGameMode() != GameMode.CREATIVE) {
            bottom.getWorld().dropItem(location, LinkPortalItem.createItemStack(color));
        }
        bottom.getWorld().playSound(location, Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.BLOCKS, 0.6f, 1.6f);
    }

    /** Players holding a light block in creative mode can target ours. */
    @Override
    public void onBlockBreak(final BlockBreakEvent event, final PlacedBlock placement) {
        event.setCancelled(true);
        final PlacedBlock root = rootAt(placement.block());
        if (root != null) breakPortal(event.getPlayer(), root);
    }

    @Override
    public void onRemoved(final PlacedBlock placement) {
        if (placement.parent() == null) rings.delete(placement.block());
    }

    // --- Entities

    /** The center of both blocks. */
    public static Location center(final Block bottom) {
        return bottom.getLocation().add(0.5, 1.0, 0.5);
    }

    private static Location displayLocation(final PlacedBlock root) {
        final Location location = center(root.block());
        final BlockFace face = getFace(root);
        if (face == null) return location;
        final double distance = 0.5 - WALL_GAP;
        return location
            .subtract(face.getModX() * distance, 0.0, face.getModZ() * distance)
            .setDirection(face.getDirection());
    }

    private static Location interactionLocation(final PlacedBlock root) {
        return root.block().getLocation().add(0.5, 0.0, 0.5);
    }

    private static BlockRenderers renderers() {
        return blockRegistry().getPlacements().getRenderers();
    }

    private static List<ItemDisplay> findDisplays(final PlacedBlock root) {
        return renderers().findNearby(root.block(), displayLocation(root), ItemDisplay.class, ignored -> false);
    }

    private static List<Interaction> findInteractions(final PlacedBlock root) {
        return renderers().findNearby(root.block(), interactionLocation(root), Interaction.class, ignored -> false);
    }

    @Override
    public void onRenderersLoad(final PlacedBlock placement) {
        refresh(placement);
    }

    /** Make sure that there is one of each entity, in the right color. */
    private static void refresh(final PlacedBlock root) {
        final Block block = root.block();
        if (!block.getChunk().isEntitiesLoaded()) return;
        final PersistentDataContainer tag = root.getTag();
        if (!tag.has(COLOR, PersistentDataType.STRING)) return;
        final ItemStack item = LinkPortalItem.createItemStack(getColor(root));
        final List<ItemDisplay> displays = findDisplays(root);
        for (int i = 1; i < displays.size(); i += 1) displays.get(i).remove();
        if (!displays.isEmpty()) {
            displays.get(0).setItemStack(item);
        } else {
            block.getWorld().spawn(displayLocation(root), ItemDisplay.class, display -> {
                    display.setItemStack(item);
                    display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    display.setBrightness(new Display.Brightness(15, 15));
                    display.setBillboard(getFace(root) == null ? Display.Billboard.VERTICAL : Display.Billboard.FIXED);
                    renderers().bind(display, block);
                });
        }
        final List<Interaction> interactions = findInteractions(root);
        for (int i = 1; i < interactions.size(); i += 1) interactions.get(i).remove();
        if (interactions.isEmpty()) {
            block.getWorld().spawn(interactionLocation(root), Interaction.class, interaction -> {
                    interaction.setInteractionWidth(0.98f);
                    interaction.setInteractionHeight(1.98f);
                    interaction.setResponsive(true);
                    renderers().bind(interaction, block);
                });
        }
    }

    /** Describe the portal in chat. */
    public static Component describe(final PlacedBlock root) {
        final LinkPortalColor color = getColor(root);
        final UUID owner = getOwner(root);
        if (ADMIN_OWNER.equals(owner)) return text(color.displayName + " Admin Portal", color.textColor);
        final String ownerName = owner != null ? PlayerCache.nameForUuid(owner) : null;
        return text((ownerName != null ? ownerName : "Somebody") + "'s " + color.displayName + " Portal", color.textColor);
    }
}
