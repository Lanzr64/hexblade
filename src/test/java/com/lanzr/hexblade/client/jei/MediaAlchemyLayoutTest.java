package com.lanzr.hexblade.client.jei;

import com.lanzr.hexblade.recipe.MediaAlchemyRecipe;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class MediaAlchemyLayoutTest {
    @Test void balancesRowsAndCentersShortLastRow() {
        checkRows(4, 2, 2);
        checkRows(6, 3, 3);
        checkRows(9, 3, 3, 3);
        checkRows(11, 4, 4, 3);
        checkRows(25, 5, 5, 5, 5, 5);
    }

    private static void checkRows(int count, int... sizes) {
        var layout = new MediaAlchemyLayout(count, MediaAlchemyLayout.categoryHeight(25));
        int index = 0;
        int previousY = -1;
        int firstRowCenter = layout.inputX(0) + layout.inputX(sizes[0] - 1);
        for (int size : sizes) {
            int y = layout.inputY(index);
            assertTrue(y > previousY);
            assertEquals(firstRowCenter, layout.inputX(index) + layout.inputX(index + size - 1), 1);
            for (int i = 0; i < size; i++) assertEquals(y, layout.inputY(index++));
            previousY = y;
        }
        assertEquals(count, index);
    }

    @Test void slotsStayInsideCategoryAndClearOfCostForAllSizes() {
        for (int largest = 1; largest <= MediaAlchemyRecipe.MAX_INPUTS; largest++) {
            int height = MediaAlchemyLayout.categoryHeight(largest);
            for (int count = 1; count <= largest; count++) {
                var layout = new MediaAlchemyLayout(count, height);
                int labelLeft = layout.arrowCenterX() - layout.costWidth() / 2;
                assertTrue(layout.costWidth() >= 35);
                assertTrue(labelLeft + layout.costWidth() <= layout.outputX() - 1);
                assertTrue(layout.outputX() + 17 <= MediaAlchemyLayout.WIDTH);
                for (int i = 0; i < count; i++) {
                    int x = layout.inputX(i);
                    int y = layout.inputY(i);
                    assertTrue(x >= 1 && x + 17 <= labelLeft);
                    assertTrue(y >= 1 && y + 17 <= height);
                    for (int j = 0; j < i; j++) {
                        assertTrue(Math.abs(x - layout.inputX(j)) >= 18 || Math.abs(y - layout.inputY(j)) >= 18);
                    }
                }
            }
        }
    }
}
