package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.entity.EntityPlayer;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.ByteEntityMetadata;
import org.junit.jupiter.api.Test;

import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/** Stopping with the chestplate on, after the server has said that the glide is over and early() has hidden that. */
class SteadyStopTest {
    private final Steady steady = new Steady(new Pongs(), new SaverWatch());

    /** @param told whether the server has said that the glide is over */
    private void inARound(boolean told) throws Exception {
        CACHE.getPlayerCache().setThePlayer((EntityPlayer) new EntityPlayer(true).setEntityId(1));
        set("plate", true);
        set("sinceOut", 1);
        glide(!told);
        steady.early(true);
        assertTrue(Steady.gliding());
    }

    private void set(String name, Object to) throws Exception {
        var field = Steady.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(steady, to);
    }

    private static void glide(boolean on) { CACHE.getPlayerCache().getThePlayer().getMetadata().put(0, new ByteEntityMetadata(0, MetadataTypes.BYTE, (byte) (on ? 0x80 : 0))); }

    @Test void waitsForTheMessageThatIsStillOnItsWay() throws Exception {
        inARound(false);
        steady.reset();
        assertTrue(Steady.gliding());
        glide(false);
        steady.early(true);
        assertFalse(Steady.gliding());
    }

    @Test void noGlideIsLeftAfterStopping() throws Exception {
        inARound(true);
        steady.reset();
        assertFalse(Steady.gliding());
    }

    @Test void noGlideIsLeftAfterTouchingTheGround() throws Exception {
        inARound(true);
        steady.tick(false, 8, false, false, 0, 0, 0, 0);
        assertFalse(Steady.gliding());
    }
}
