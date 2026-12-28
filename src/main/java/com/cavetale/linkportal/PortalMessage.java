package com.cavetale.linkportal;

import com.cavetale.core.util.Json;
import com.cavetale.mytems.item.linkportal.LinkPortalColor;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * Ask the server of the target portal to fetch a player. If the target
 * is gone or unsafe, that server passes the message on to the next one
 * in the ring, until it arrives back at the origin.
 */
public record PortalMessage(
    UUID player,
    float yaw,
    float pitch,
    int originId,
    UUID owner,
    LinkPortalColor color,
    int portalId,
    String world,
    int x,
    int y,
    int z
) {
    public static final String CHANNEL = "linkportal:travel";

    public static PortalMessage of(final Player player, final SQLPortal origin, final LinkPortalColor color, final SQLPortal target) {
        final Location location = player.getLocation();
        return new PortalMessage(
            player.getUniqueId(),
            location.getYaw(),
            location.getPitch(),
            origin.getId(),
            origin.getOwner(),
            color,
            target.getId(),
            target.getWorld(),
            target.getX(),
            target.getY(),
            target.getZ()
        );
    }

    /** The same journey to another portal. */
    public PortalMessage withTarget(final SQLPortal target) {
        return new PortalMessage(
            player,
            yaw,
            pitch,
            originId,
            owner,
            color,
            target.getId(),
            target.getWorld(),
            target.getX(),
            target.getY(),
            target.getZ()
        );
    }

    /**
     * Would moving on to this portal complete the circle? The origin
     * could be gone by now, so passing its position counts as well.
     */
    public boolean reachesOrigin(final int nextId) {
        return portalId < nextId
            ? portalId < originId && originId <= nextId
            : portalId < originId || originId <= nextId;
    }

    public String serialize() {
        return Json.serialize(this);
    }

    /** Return the message or null if it is invalid. */
    public static PortalMessage deserialize(final String payload) {
        final PortalMessage message = Json.deserialize(payload, PortalMessage.class);
        return message != null
            && message.player != null
            && message.owner != null
            && message.color != null
            && message.world != null
            ? message
            : null;
    }

    public String describeTarget() {
        return "portal #" + portalId + " at " + world + " " + x + " " + y + " " + z;
    }
}
