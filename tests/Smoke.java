package jp.poteto.hyperscan;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.nio.ByteBuffer;

public final class Smoke {
    static int checks;
    static void eq(Object actual,Object expected) {
        if (!java.util.Objects.equals(actual,expected)) throw new AssertionError("Expected: "+expected+" got: "+actual);
        checks++;
    }
    static String roundTrip(QrDecode d,String text,boolean invert,int stride) throws Exception {
        int w=288,h=288,row=w*stride+32;
        BitMatrix code=new QRCodeWriter().encode(text,BarcodeFormat.QR_CODE,160,160);
        ByteBuffer pixels=ByteBuffer.allocateDirect(row*h+8);
        for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
            boolean ink=x>=64 && x<224 && y>=64 && y<224 && code.get(x-64,y-64);
            pixels.put(8+y*row+x*stride,(byte)(ink!=invert ? 0:255));
        }
        pixels.position(8);
        return d.read(pixels,w,h,row,stride);
    }
    static String edgeCode() throws Exception {
        int w=640,h=360;
        String payload="https://example.org/edge";
        BitMatrix code=new QRCodeWriter().encode(payload,BarcodeFormat.QR_CODE,128,128);
        byte[] frame = new byte[w*h];
        java.util.Arrays.fill(frame,(byte)255);
        for (int y=0;y<128;y++) for (int x=0;x<128;x++) {
            if(code.get(x,y)) frame[(113+y)*w+(4+x)]=0;
        }
        return new QrDecode().read(ByteBuffer.wrap(frame),w,h,w,1);
    }
    public static void main(String[] args) throws Exception {
        var f=ScanRoutes.classify(" FIDO:/01629 ");
        eq(f.kind(),ScanRoutes.Kind.FIDO);
        eq(f.target(),"fido:/01629");
        eq(f.label(),"");
        eq(ScanRoutes.classify("Fido:/0").kind(),ScanRoutes.Kind.FIDO);
        eq(ScanRoutes.classify("FIDO://123").kind(),ScanRoutes.Kind.INVALID_FIDO);
        eq(ScanRoutes.classify("FIDO:/12%33").kind(),ScanRoutes.Kind.INVALID_FIDO);
        eq(ScanRoutes.classify("FIDO:/123?x=1").kind(),ScanRoutes.Kind.INVALID_FIDO);
        eq(ScanRoutes.classify("fido:/"+"1".repeat(2049)).kind(),ScanRoutes.Kind.INVALID_FIDO);
        eq(ScanRoutes.classify("https://example.org/a").label(),"example.org");
        eq(ScanRoutes.classify("HTTPS://example.org").target(),"https://example.org");
        eq(ScanRoutes.classify("https://trusted.example@phishing.example").kind(),ScanRoutes.Kind.TEXT);
        eq(ScanRoutes.classify("intent://untrusted").kind(),ScanRoutes.Kind.TEXT);
        eq(ScanRoutes.classify("javascript:alert(1)").kind(),ScanRoutes.Kind.TEXT);
        eq(ScanRoutes.classify("content://untrusted").kind(),ScanRoutes.Kind.TEXT);
        eq(edgeCode(),"https://example.org/edge");
        var reader=new QrDecode();
        eq(roundTrip(reader,"https://example.org",false,1),"https://example.org");
        eq(roundTrip(reader,"FIDO:/12345678",false,2),"FIDO:/12345678");
        reader.resetCadence();
        eq(roundTrip(reader,"FIDO:/12345678",true,1),"FIDO:/12345678");
        eq(reader.read(ByteBuffer.allocate(5),100,100,100,1),null);
        eq(reader.read(ByteBuffer.allocate(10000),100,100,1,1),null);
        eq(reader.read(ByteBuffer.allocate(10000),100,100,100,1),null);
        System.out.println(checks+" checks passed (host JVM, synthetic QR fixtures including inverted and padded Y planes)");
    }
}
