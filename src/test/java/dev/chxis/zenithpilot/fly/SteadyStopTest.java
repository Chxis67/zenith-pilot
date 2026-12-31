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

    /** A "no glide" right behind the start is passed over. Whether it was true shows by the answer to the start. */
    @Test void asksAgainWhenTheStartIsNotAnswered() throws Exception {
        for (boolean glides : new boolean[] {true, false}) {
            CACHE.getPlayerCache().setThePlayer((EntityPlayer) new EntityPlayer(true).setEntityId(1));
            steady.told(false);
            set("afterStop", true);
            set("clear", 1);
            set("sinceStart", 1);
            glide(false);
            lost();
            assertTrue(Steady.gliding());
            steady.told(glides);
            set("sinceStart", 26);
            assertFalse(noGlide());
            set("sinceStart", 27);
            assertEquals(!glides, noGlide());
        }
    }

    private void lost() throws Exception {
        var method = Steady.class.getDeclaredMethod("lost", float.class, float.class);
        method.setAccessible(true);
        method.invoke(steady, 0F, 0F);
    }

    private boolean noGlide() throws Exception {
        var method = Steady.class.getDeclaredMethod("noGlide");
        method.setAccessible(true);
        return (boolean) method.invoke(steady);
    }

    @Test void noGlideIsLeftAfterTouchingTheGround() throws Exception {
        inARound(true);
        steady.tick(false, 8, false, false, 0, 0, 0, 0);
        assertFalse(Steady.gliding());
    }
}
