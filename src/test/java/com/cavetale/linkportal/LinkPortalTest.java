package com.cavetale.linkportal;

import com.cavetale.mytems.item.linkportal.LinkPortalColor;
import com.winthier.sql.SQLDatabase;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class LinkPortalTest {
    @Test
    public void everyDyeHasOneColor() {
        final Set<LinkPortalColor> found = EnumSet.noneOf(LinkPortalColor.class);
        for (final DyeColor dye : DyeColor.values()) {
            found.add(LinkPortalColor.ofDye(Material.valueOf(dye.name() + "_DYE")));
        }
        assertEquals(EnumSet.allOf(LinkPortalColor.class), found);
        assertNull(LinkPortalColor.ofDye(Material.STONE));
        assertNull(LinkPortalColor.forName(null));
    }

    @Test
    public void messageSurvivesSerialization() {
        final PortalMessage message = new PortalMessage(
            UUID.randomUUID(), 12.5f, -3f,
            3, UUID.randomUUID(), LinkPortalColor.PINK,
            7, "eins", -100, 64, 2000
        );
        assertEquals(message, PortalMessage.deserialize(message.serialize()));
        assertNull(PortalMessage.deserialize("{}"));
    }

    @Test
    public void tableCreation() {
        final String create = SQLDatabase.testTableCreation(SQLPortal.class);
        System.out.println(create);
        assertTrue(create.contains("(`owner`, `color`)"));
    }

    private static boolean reachesOrigin(final int originId, final int portalId, final int nextId) {
        return new PortalMessage(
            UUID.randomUUID(), 0f, 0f,
            originId, UUID.randomUUID(), LinkPortalColor.PINK,
            portalId, "eins", 0, 64, 0
        ).reachesOrigin(nextId);
    }

    @Test
    public void circleEndsAtOrigin() {
        assertFalse(reachesOrigin(3, 5, 7));
        assertFalse(reachesOrigin(3, 7, 1));
        assertTrue(reachesOrigin(3, 1, 3));
        assertTrue(reachesOrigin(3, 7, 3));
        // The origin is gone
        assertTrue(reachesOrigin(3, 1, 5));
        assertTrue(reachesOrigin(3, 7, 5));
        assertTrue(reachesOrigin(9, 7, 5));
        assertTrue(reachesOrigin(3, 5, 5));
    }
}
