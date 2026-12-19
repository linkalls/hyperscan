package jp.poteto.hyperscan;

import java.nio.ByteBuffer;

/** Samples the center while leaving the camera buffer position and limit untouched. */
final class QuickCrop {
    private byte[] pixels = new byte[0];
    int width, height;

    byte[] sample(ByteBuffer input, int w, int h, int rowStride, int pixelStride) {
        return sample(input,w,h,rowStride,pixelStride,false);
    }

    byte[] sample(ByteBuffer input, int w, int h, int rowStride, int pixelStride, boolean full) {
        // Keep the inexpensive path for the camera's ordinary contiguous Y plane.
        // Padded rows are okay; uncommon pixel-interleaved layouts retain the old path.
        if (pixelStride != 1 || w < 352 || h < 320 || rowStride < w
                || (long) (h - 1) * rowStride + w > input.remaining()) return null;
        int stride=full ? 3 : 4;
        int sw=full?w/stride:(w*3)/16, sh=full?h/stride:h/8;
        if (pixels.length != sw * sh) pixels = new byte[sw * sh];
        int left = (w - (sw - 1)*stride) / 2;
        int top = (h - (sh - 1)*stride) / 2;
        int origin = input.position() + top * rowStride + left;
        if (input.hasArray()) {
            byte[] bytes = input.array();
            int base = input.arrayOffset() + origin;
            for (int y = 0; y < sh; y++) {
                int in = base + y * stride * rowStride, out = y * sw;
                for (int x = 0; x < sw; x++) pixels[out + x] = bytes[in + x*stride];
            }
        } else {
            for (int y = 0; y < sh; y++) {
                int in = origin + y * stride * rowStride, out = y * sw;
                for (int x = 0; x < sw; x++) pixels[out + x] = input.get(in + x*stride);
            }
        }
        width = sw; height = sh;
        return pixels;
    }
}
