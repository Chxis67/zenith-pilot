package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.entity.EntityPlayer;
import org.junit.jupiter.api.Test;

import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/** Stopping with the chestplate on, after the server has said that the glide is over and early() has hidden that. */
class SteadyStopTest {
    private final Steady steady = new Steady(new Pongs(), new SaverWatch());

    private void inARound() throws Exception {
        CACHE.getPlayerCache().setThePlayer((EntityPlayer) new EntityPlayer(true).setEntityId(1));
        var plate = Steady.class.getDeclaredField("plate");
        plate.setAccessible(true);
        plate.set(steady, true);
        steady.early(true);
        assertTrue(Steady.gliding());
    }

    @Test void noGlideIsLeftAfterStopping() throws Exception {
        inARound();
        steady.reset();
        assertFalse(Steady.gliding());
    }

    @Test void noGlideIsLeftAfterTouchingTheGround() throws Exception {
        inARound();
        steady.tick(false, 8, false, false, 0, 0, 0, 0);
        assertFalse(Steady.gliding());
    }
}
