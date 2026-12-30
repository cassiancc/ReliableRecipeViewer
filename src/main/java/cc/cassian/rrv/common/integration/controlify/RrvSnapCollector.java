package cc.cassian.rrv.common.integration.controlify;

import cc.cassian.rrv.common.overlay.ItemSlot;
import dev.isxander.controlify.api.screenop.SnapPoint;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

final class RrvSnapCollector {

    private final Map<Long, SnapPoint> points = new LinkedHashMap<>();

    void addBounds(int x, int y, int width, int height) {
        if (width <= 0 || height <= 0)
            return;

        int range = Math.max(width, height) - 1;
        if (range <= 0)
            return;

        int centerX = x + width / 2;
        int centerY = y + height / 2;
        long key = ((long) centerX << 32) | (centerY & 0xffffffffL);
        SnapPoint existing = this.points.get(key);
        if (existing == null || range > existing.range()) {
            this.points.put(key, new SnapPoint(centerX, centerY, range));
        }
    }

    void addItemSlot(ItemSlot slot) {
        if (slot == null)
            return;

        this.addBounds(slot.getX(), slot.getY(), ItemSlot.ITEM_ENTRY_SIZE, ItemSlot.ITEM_ENTRY_SIZE);
    }

    void emit(Consumer<SnapPoint> output) {
        this.points.values().forEach(output);
    }
}
