package com.lanzr.hexblade.client;

import com.lanzr.hexblade.client.KatanaSlashEffect.Color;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

final class KatanaSlashColorTest {
    @Test void defaultKeepsTheOriginalPaletteAndDyesKeepTheWhiteEdge() {
        Color violet = new Color(0x7735DD);
        Color white = new Color(0xFFFFFF);
        assertSame(violet, violet.tinted(0));
        assertSame(white, white.tinted(0xFFFF0000));
        assertSame(white, white.tinted(0xFF000000));
    }

    @Test void dyeReplacesHueWithoutFlatteningLightAndDarkStops() {
        Color shade = new Color(0.43F, 0.12F, 1);
        Color highlight = new Color(1, 0.9F, 1);
        assertEquals(new Color(1, 0.12F, 0.12F), shade.tinted(0xFFFF0000));
        assertEquals(new Color(0.9F, 1, 1), highlight.tinted(0xFF00FFFF));
        assertEquals(new Color(0.12F, 0.12F, 0.12F), shade.tinted(0xFF000000));
        assertEquals(new Color(0.9F, 0.9F, 0.9F), highlight.tinted(0xFF000000));
    }

    @Test void avatarAddsWhiteWithoutLosingTheOriginalPigment() {
        assertEquals(0xffffffff, IntentMesh.avatarTint(0xffffff));
        int pale = IntentMesh.avatarTint(0x00ffff);
        assertEquals(0xff00ffff, pale & 0xff00ffff);
        assertEquals(255 * .18, (pale >> 16) & 255, 1);
        assertEquals(pale, IntentMesh.avatarTint(0xff00ffff));
    }

    @Test void onlyEchoSlashesMixInFortyFivePercentWhite() {
        assertEquals(0, KatanaSlashEffect.slashTint(0, false));
        assertEquals(0xff00ffff, KatanaSlashEffect.slashTint(0xff00ffff, false));
        int echo = KatanaSlashEffect.slashTint(0xff00ffff, true);
        assertEquals(0xff00ffff, echo & 0xff00ffff);
        assertEquals(255 * .45, (echo >> 16) & 255, 1);
        assertEquals(0xffffffff, KatanaSlashEffect.slashTint(0xffffff, true));
    }

    @Test void coloringOneSlashDoesNotChangeTheNext() {
        Color original = new Color(0x5A14BC);
        original.tinted(0xFFFF0000);
        assertEquals(new Color(0x5A14BC), original.tinted(0));
        assertEquals(new Color(0x14BC14), original.tinted(0xFF00FF00));
    }
}
