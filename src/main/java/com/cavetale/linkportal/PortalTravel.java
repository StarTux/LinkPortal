package com.cavetale.linkportal;

import com.cavetale.core.command.RemotePlayer;
import com.cavetale.core.connect.Connect;
import com.cavetale.core.connect.NetworkServer;
import com.cavetale.core.event.connect.ConnectMessageEvent;
import com.cavetale.mytems.block.PlacedBlock;
import com.cavetale.mytems.item.linkportal.LinkPortalColor;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/**
 * Move players from one portal to the next. The server with the target
 * portal always has the final say, even if it is this one. Portals are
 * mere decoration on servers where this is not registered.
 */
@RequiredArgsConstructor
public final class PortalTravel implements Listener {
    /** Ignore further portals until the journey ends, or this much time has passed. */
    private static final Duration JOURNEY_TIMEOUT = Duration.ofSeconds(2);
    /** Players may drop this far below a portal. */
    private static final int MAX_DROP = 3;
    private static final Component NOWHERE = text("This portal leads nowhere yet", GRAY);
    private final LinkPortalPlugin plugin;
    private final PortalRings rings;
    private final Map<UUID, Instant> journeys = new HashMap<>();

    @EventHandler
    private void onPlayerQuit(final PlayerQuitEvent event) {
        journeys.remove(event.getPlayer().getUniqueId());
    }

    // --- Departure

    /**
     * Travel starts when a player enters the portal from outside.
     * Arriving players stand inside a portal and have to leave it first.
     */
    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    private void onPlayerMove(final PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) return;
        final PlacedBlock root = plugin.getPortalBlock().rootAt(event.getTo().getBlock());
        if (root == null || root == plugin.getPortalBlock().rootAt(event.getFrom().getBlock())) return;
        final Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || player.isDead()) return;
        enter(player, root);
    }

    private void enter(final Player player, final PlacedBlock root) {
        final Instant now = Instant.now();
        final Instant timeout = journeys.get(player.getUniqueId());
        if (timeout != null && now.isBefore(timeout)) return;
        journeys.put(player.getUniqueId(), now.plus(JOURNEY_TIMEOUT));
        final Block block = root.block();
        final LinkPortalColor color = PortalBlock.getColor(root);
        rings.find(block, portal -> {
                if (portal != null && portal.parseColor() == color) {
                    depart(player, portal, color);
                    return;
                }
                // The block knows better, unless it was just broken.
                if (PlacedBlock.at(block) != root) return;
                plugin.getLogger().warning("Restoring missing portal at " + block.getWorld().getName()
                                           + " " + block.getX() + " " + block.getY() + " " + block.getZ());
                plugin.getPortalBlock().append(root);
                rings.find(block, restored -> {
                        if (restored != null) depart(player, restored, color);
                    });
            });
    }

    private void depart(final Player player, final SQLPortal origin, final LinkPortalColor color) {
        rings.findNext(origin.getOwner(), color, origin.getId(), target -> {
                if (!player.isOnline()) return;
                if (target == null || target.getId().equals(origin.getId())) {
                    journeys.remove(player.getUniqueId());
                    player.sendActionBar(NOWHERE);
                    return;
                }
                send(PortalMessage.of(player, origin, color, target), target.getServer());
            });
    }

    /** Hand the message to the server of the target portal. */
    private void send(final PortalMessage message, final String serverName) {
        if (NetworkServer.of(serverName).isThisServer()) {
            receive(message);
            return;
        }
        if (!Connect.get().serverIsOnline(serverName)) {
            tell(message, text("The other side is offline", RED));
            return;
        }
        final Player player = Bukkit.getPlayer(message.player());
        if (player != null) {
            player.playSound(player.getLocation(), Sound.BLOCK_PORTAL_TRIGGER, SoundCategory.BLOCKS, 0.3f, 2f);
        }
        Connect.get().sendMessage(serverName, PortalMessage.CHANNEL, message.serialize());
    }

    // --- Arrival

    @EventHandler
    private void onConnectMessage(final ConnectMessageEvent event) {
        if (!PortalMessage.CHANNEL.equals(event.getChannel())) return;
        final PortalMessage message = PortalMessage.deserialize(event.getPayload());
        if (message == null) {
            plugin.getLogger().severe("Invalid message from " + event.getOriginServer() + ": " + event.getPayload());
            return;
        }
        receive(message);
    }

    private void receive(final PortalMessage message) {
        final World world = Bukkit.getWorld(message.world());
        if (world == null) {
            skip(message, "World not loaded");
            return;
        }
        // Do not turn off chunk generation. Chunks saved before 26.4 count
        // as unfinished until they are upgraded, and would not load.
        world.getChunkAtAsync(message.x() >> 4, message.z() >> 4, true, chunk -> {
                arrive(message, world.getBlockAt(message.x(), message.y(), message.z()));
            });
    }

    private void arrive(final PortalMessage message, final Block block) {
        final PlacedBlock root = plugin.getPortalBlock().rootAt(block);
        if (root == null || !root.block().equals(block)) {
            // Mytems adopts our blocks one tick after this plugin starts.
            final PlacedBlock placement = PlacedBlock.at(block);
            if (placement != null && !placement.type().isHandled()) {
                skip(message, "Block not loaded");
                return;
            }
            rings.delete(message.portalId());
            skip(message, "Not in the world, deleting it");
            return;
        }
        if (!isSafe(block)) {
            skip(message, "Not safe");
            return;
        }
        final BlockFace face = PortalBlock.getFace(root);
        final Location location = block.getLocation().add(0.5, 0.0, 0.5);
        if (face != null) {
            location.setDirection(face.getDirection());
        } else {
            location.setYaw(message.yaw());
        }
        location.setPitch(message.pitch());
        final Player player = Bukkit.getPlayer(message.player());
        if (player != null) {
            player.teleportAsync(location, TeleportCause.PLUGIN).thenAccept(success -> {
                    if (success) welcome(player);
                });
            return;
        }
        final RemotePlayer remotePlayer = Connect.get().getRemotePlayer(message.player());
        if (remotePlayer == null) return;
        remotePlayer.bring(plugin, location, arrived -> {
                if (arrived == null) return;
                Bukkit.getScheduler().runTask(plugin, () -> welcome(arrived));
            });
    }

    /** Move on to the portal after an unusable one, but go around only once. */
    private void skip(final PortalMessage message, final String reason) {
        plugin.getLogger().warning("Skipping " + message.describeTarget() + ": " + reason);
        rings.findNext(message.owner(), message.color(), message.portalId(), next -> {
                if (next == null || message.reachesOrigin(next.getId())) {
                    tell(message, NOWHERE);
                    return;
                }
                send(message.withTarget(next), next.getServer());
            });
    }

    private void welcome(final Player player) {
        journeys.remove(player.getUniqueId());
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_TELEPORT, SoundCategory.PLAYERS, 0.5f, 1.2f);
    }

    /** Tell the player why the journey ended early. */
    private void tell(final PortalMessage message, final Component text) {
        journeys.remove(message.player());
        final Player localPlayer = Bukkit.getPlayer(message.player());
        if (localPlayer != null) {
            localPlayer.sendActionBar(text);
            return;
        }
        final RemotePlayer player = Connect.get().getRemotePlayer(message.player());
        if (player != null) player.sendMessage(text);
    }

    /** Things may have changed around a portal since it was placed. */
    private static boolean isSafe(final Block bottom) {
        if (!bottom.isPassable() || !bottom.getRelative(BlockFace.UP).isPassable()) return false;
        for (int i = 1; i <= MAX_DROP + 1; i += 1) {
            final Block block = bottom.getRelative(0, -i, 0);
            switch (block.getType()) {
            case LAVA, FIRE, SOUL_FIRE, MAGMA_BLOCK, CAMPFIRE, SOUL_CAMPFIRE, CACTUS, POWDER_SNOW,
                WITHER_ROSE, SWEET_BERRY_BUSH, POINTED_DRIPSTONE, END_PORTAL, NETHER_PORTAL:
                return false;
            case WATER: return true;
            default: break;
            }
            if (!block.isPassable()) return true;
        }
        return false;
    }
}
