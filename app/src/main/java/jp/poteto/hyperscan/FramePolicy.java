package jp.poteto.hyperscan;

import java.nio.ByteBuffer;

final class FramePolicy {
    static boolean wideAttempt(int frame) { return frame % 3 == 0; }

    static boolean copyY(ByteBuffer source, byte[] gray, int w, int h, int rowStride, int pixelStride) {
        if (w <= 0 || h <= 0 || pixelStride <= 0 || (long) w * h > gray.length
                || rowStride < (long) (w - 1) * pixelStride + 1) return false;
        long needed = (long) (h - 1) * rowStride + (long) (w - 1) * pixelStride + 1;
        if (needed > source.remaining()) return false;
        int origin = source.position();
        if (pixelStride == 1) {
            ByteBuffer view = source.duplicate();
            if (rowStride == w) view.get(gray, 0, w * h);
            else for (int row = 0; row < h; row++) {
                view.position(origin + row * rowStride);
                view.get(gray, row * w, w);
            }
        } else for (int row = 0; row < h; row++) for (int col = 0; col < w; col++)
            gray[row * w + col] = source.get(origin + row * rowStride + col * pixelStride);
        return true;
    }
}
