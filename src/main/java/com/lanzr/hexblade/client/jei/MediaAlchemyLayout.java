package com.lanzr.hexblade.client.jei;

record MediaAlchemyLayout(int count, int height) {
    static final int WIDTH = 158;
    private static final int SLOT = 18;
    private static final int STEP = SLOT + 1;
    private static final int MIN_GAP = 42;

    private static int columns(int count) {
        return (int) Math.ceil(Math.sqrt(count));
    }

    private static int rows(int count) {
        int columns = columns(count);
        return (count + columns - 1) / columns;
    }

    static int categoryHeight(int largestCount) {
        return Math.max(3, rows(largestCount)) * STEP + 1;
    }

    // Split spare space between the outer margins and the gap around the arrow.
    private int margin() {
        int gridWidth = columns(count) * STEP - 1;
        return (WIDTH - gridWidth - SLOT - MIN_GAP) / 4;
    }

    // JEI expects the item origin, one pixel inside the slot background.
    int inputX(int index) {
        int columns = columns(count);
        int rowStart = index / columns * columns;
        int rowSize = Math.min(columns, count - rowStart);
        return margin() + 1 + (columns - rowSize) * STEP / 2 + (index % columns) * STEP;
    }

    int inputY(int index) {
        return centerY() - (rows(count) - 1) * STEP / 2 + (index / columns(count)) * STEP;
    }

    int centerY() {
        return (height - SLOT) / 2 + 1;
    }

    int outputX() {
        return WIDTH - margin() - SLOT + 1;
    }

    int arrowCenterX() {
        return (WIDTH + (columns(count) - 1) * STEP) / 2;
    }

    int costWidth() {
        return WIDTH - 2 * margin() - SLOT - (columns(count) * STEP - 1) - 4;
    }
}
