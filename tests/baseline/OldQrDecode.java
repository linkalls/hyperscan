package jp.poteto.hyperscan;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import java.nio.ByteBuffer;
import java.util.*;

final class OldQrDecode {
    private final MultiFormatReader quick = reader(false);
    private final MultiFormatReader wide = reader(true);
    private byte[] gray = new byte[0];
    private int attempts;

    private static MultiFormatReader reader(boolean recovery) {
        var reader = new MultiFormatReader();
        Map<DecodeHintType,Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        if (recovery) {
            hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
            hints.put(DecodeHintType.ALSO_INVERTED, Boolean.TRUE);
        }
        reader.setHints(hints);
        return reader;
    }

    void resetCadence() { attempts=0; }

    String read(ByteBuffer source, int w, int h, int rowStride, int pixelStride) {
        long area = (long) w * h;
        if (w < 1 || h < 1 || area > 2_100_000 || source.remaining() < area) return null;
        if (gray.length != (int) area) gray = new byte[(int) area];
        if (!FramePolicy.copyY(source,gray,w,h,rowStride,pixelStride)) return null;
        int x = w/8, y = h/8;
        boolean recovery = FramePolicy.wideAttempt(attempts++);
        String text = decode(quick, w, h, x, y, w-2*x, h-2*y);
        return text != null || !recovery ? text : decode(wide, w, h, 0, 0, w, h);
    }
    private String decode(MultiFormatReader decoder, int w, int h, int x, int y, int cw, int ch) {
        LuminanceSource image = new PlanarYUVLuminanceSource(gray,w,h,x,y,cw,ch,false);
        try {
            return decoder.decodeWithState(new BinaryBitmap(new HybridBinarizer(image))).getText();
        } catch (NotFoundException noCode) { return null; }
        finally { decoder.reset(); }
    }
}
