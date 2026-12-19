package jp.poteto.hyperscan;

import com.google.zxing.*;
import com.google.zxing.qrcode.QRCodeWriter;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;

public class DecodeBench {
    static final int W=1280,H=720, N=120;
    static final String URL="https://example.org/qr-test", DENSE="FIDO:/"+"14523964".repeat(23);
    static ByteBuffer scene(String data, int side, int x, int y, boolean invert) throws Exception {
        byte[] pixel = new byte[W*H]; Random r=new Random(5);
        for(int v=0;v<H;v++) for(int u=0;u<W;u++)
            pixel[v*W+u]=(byte)(190+u/32+r.nextInt(17));
        if(data!=null) {
            var b=new QRCodeWriter().encode(data, BarcodeFormat.QR_CODE,side,side);
            for(int j=0;j<side;j++) for(int i=0;i<side;i++)
                pixel[(j+y)*W+i+x]= (byte)(b.get(i,j)!=invert ? 16+r.nextInt(12) : 230+r.nextInt(12));
        }
        return ByteBuffer.wrap(pixel);
    }
    interface Reader {String read(ByteBuffer b);}
    static long time(Reader reader,ByteBuffer frame,String expected,boolean check) {
        long start=System.nanoTime();
        String found=reader.read(frame);
        long elapsed=System.nanoTime()-start;
        if(check && !java.util.Objects.equals(expected,found)) throw new AssertionError("Wrong decode");
        return elapsed;
    }
    static void run(String name, ByteBuffer img,String expected) {
        var old=new OldQrDecode(); var latest=new QrDecode();
        Reader a=b->old.read(b,W,H,W,1), f=b->latest.read(b,W,H,W,1);
        for(int i=0;i<60;i++){time(a,img,expected,false);time(f,img,expected,false);}
        long[] at=new long[N], ft=new long[N];int ahit=0,fhit=0;
        for(int i=0;i<N;i++){
            if(i%2==0){at[i]=time(a,img,expected,false);ft[i]=time(f,img,expected,false);}
            else{ft[i]=time(f,img,expected,false);at[i]=time(a,img,expected,false);}
        }
        // Separate coverage pass: count how often identical frames yield the correct decode.
        for(int i=0;i<N;i++){
            if(java.util.Objects.equals(expected,a.read(img))) ahit++;
            if(java.util.Objects.equals(expected,f.read(img))) fhit++;
        }
        if (expected!=null && (fhit<ahit || fhit==0)) throw new AssertionError(name+" regressed");
        if (expected==null && (ahit!=N||fhit!=N)) throw new AssertionError("false positive");
        Arrays.sort(at);Arrays.sort(ft);
        System.out.printf("%s median %.3f -> %.3f ms, p95 %.3f -> %.3f ms; correct %d -> %d / %d%n",
                name,at[N/2]/1e6,ft[N/2]/1e6,at[N*95/100]/1e6,ft[N*95/100]/1e6,ahit,fhit,N);
    }
    public static void main(String[] args)throws Exception {
        run("normal center",scene(URL,210,540,250,false),URL);
        run("normal edge",scene(URL,210,24,240,false),URL);
        run("dense small",scene(DENSE,120,600,300,false),DENSE);
        run("inverted",scene(URL,210,540,250,true),URL);
        run("no QR",scene(null,0,0,0,false),null);
    }
}
