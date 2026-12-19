package jp.poteto.hyperscan;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.common.GlobalHistogramBinarizer;

import java.nio.ByteBuffer;
import java.util.*;

final class ReferenceQr019 {
    private final MultiFormatReader quick = reader(false);
    private final MultiFormatReader wide = reader(true);
    private byte[] gray = new byte[0], fast = new byte[0];
    private int attempts;
    private final QuickCrop preview = new QuickCrop(), edge = new QuickCrop();
    private String lastPath = "none";
    String path() { return lastPath; }
    private final QrRecovery repair = new QrRecovery();
    private Rectify rectify;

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
        lastPath = "fallback";
        long area = (long) w * h;
        if (w < 1 || h < 1 || area > 2_100_000 || source.remaining() < area) return null;
        // For a well-lit QR close to the viewfinder centre, avoid copying the
        // full Y plane before trying a 4:1 sample. Any miss takes the unchanged
        // full-quality path, on the same frame, with the same recovery cadence.
        byte[] crop = preview.sample(source, w, h, rowStride, pixelStride);
        if (crop != null) {
            PlanarYUVLuminanceSource small = new PlanarYUVLuminanceSource(crop, preview.width,
                    preview.height, 0, 0, preview.width, preview.height, false);
            try {
                String value = quick.decodeWithState(new BinaryBitmap(new GlobalHistogramBinarizer(small))).getText();
                lastPath = "center-quarter";
                return value;
            } catch (NotFoundException noCode) {
                // Keep the existing decode below.
            } finally { quick.reset(); }
        }
        byte[] whole = edge.sample(source,w,h,rowStride,pixelStride,true);
        if(whole!=null) {
            LuminanceSource small=new PlanarYUVLuminanceSource(whole,edge.width,edge.height,0,0,edge.width,edge.height,false);
            try {
                String value=quick.decodeWithState(new BinaryBitmap(new WideThreshold(small))).getText();
                lastPath="wide-quarter";
                return value;
            } catch (NotFoundException noCode) { /* Keep native-resolution fallback. */ }
            finally { quick.reset(); }
        }
        if (gray.length != (int) area) gray = new byte[(int) area];
        if (!FramePolicy.copyY(source,gray,w,h,rowStride,pixelStride)) return null;
        boolean recovery = FramePolicy.wideAttempt(attempts++);
        // Look across the entire visible scene at half resolution before doing a native
        // resolution pass. A miss here never suppresses the high-resolution paths.
        int fw=w/2, fh=h/2;
        if (fw >= 40 && fh >= 40) {
            if (fast.length != fw*fh) fast = new byte[fw*fh];
            for (int y=0; y<fh; y++) {
                int top=(y*2)*w, bottom=top+w, out=y*fw;
                for (int x=0; x<fw; x++) {
                    int d=x*2;
                    fast[out+x]=(byte)(((gray[top+d]&255)+(gray[top+d+1]&255)
                            +(gray[bottom+d]&255)+(gray[bottom+d+1]&255)+2)>>2);
                }
            }
            String early=decode(quick, fast, fw, fh, 0, 0, fw, fh);
            if (early != null) return early;
        }
        int x = w/8, y = h/8;
        String text = decode(quick, gray, w, h, x, y, w-2*x, h-2*y);
        if (text != null || !recovery) return text;
        text = decode(wide, gray, w, h, 0, 0, w, h);
        if (text != null) return text;
        byte[] boosted = repair.contrast(gray, w, h);
        if (boosted != null) {
            text=decode(wide, boosted, w, h, 0, 0, w, h);
            if(text!=null)return text;
            return projective(boosted,w,h);
        }
        // Correct horizontal/vertical foreshortening in alternate recovery passes.
        boolean horizontal = ((attempts - 1) / 3 & 1) == 0;
        byte[] expanded = repair.stretch(gray, w, h, horizontal);
        if (expanded == null) return projective(gray,w,h);
        int ew = horizontal ? w * 2 : w;
        int eh = horizontal ? h : h * 2;
        text=decode(wide, expanded, ew, eh, 0, 0, ew, eh);
        return text!=null?text:projective(gray,w,h);
    }
    private String projective(byte[] data,int w,int h) {
        if((attempts-1)%6!=0)return null;
        if(rectify==null)rectify=new Rectify();
        return rectify.read(data,gray,w,h);
    }
    private String decode(MultiFormatReader decoder, byte[] pixels, int w, int h, int x, int y, int cw, int ch) {
        LuminanceSource image = new PlanarYUVLuminanceSource(pixels,w,h,x,y,cw,ch,false);
        try {
            return decoder.decodeWithState(new BinaryBitmap(new HybridBinarizer(image))).getText();
        } catch (NotFoundException noCode) { return null; }
        finally { decoder.reset(); }
    }
}
