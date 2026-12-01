package ru.locus.file;

import java.awt.image.BufferedImage;
import java.awt.image.Raster;

/**
 * Граница содержимого страницы долями её показанной картинки: от левого
 * и верхнего края, 0 — край листа, 1 — противоположный. Долями, а не
 * пикселями, чтобы отрисовка с другим разрешением резала то же место
 * (design.md show-trim-fit, Р2).
 */
record ContentBox(double left, double top, double right, double bottom) {

    /** Пиксель ярче этого — белое поле листа (из 255). */
    static final int NOT_WHITE = 176;

    static final ContentBox WHOLE = new ContentBox(0, 0, 1, 1);

    ContentBox {
        if (!(0 <= left && left < right && right <= 1 && 0 <= top && top < bottom && bottom <= 1)) {
            throw new IllegalArgumentException("Граница вне листа: " + left + ", " + top + ", " + right + ", " + bottom);
        }
    }

    double width() {
        return right - left;
    }

    double height() {
        return bottom - top;
    }

    /**
     * Наименьший прямоугольник со всеми «не белыми» пикселями картинки
     * в оттенках серого, расширенный на {@code margin} ширины листа
     * с каждой стороны в пределах листа. Нет ни одного — весь лист.
     */
    static ContentBox of(BufferedImage grey, double margin) {
        Raster raster = grey.getRaster();
        int width = grey.getWidth();
        int height = grey.getHeight();
        int left = width;
        int top = height;
        int right = -1;
        int bottom = -1;
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            raster.getSamples(0, y, width, 1, 0, row);
            for (int x = 0; x < width; x++) {
                if (row[x] < NOT_WHITE) {
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                    top = Math.min(top, y);
                    bottom = Math.max(bottom, y);
                }
            }
        }
        if (right < 0) {
            return WHOLE;
        }
        double marginX = margin;
        double marginY = margin * width / height;
        return new ContentBox(
                Math.max(0, (double) left / width - marginX),
                Math.max(0, (double) top / height - marginY),
                Math.min(1, (double) (right + 1) / width + marginX),
                Math.min(1, (double) (bottom + 1) / height + marginY));
    }
}
