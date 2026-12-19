package jp.poteto.hyperscan;
import java.nio.ByteBuffer;
import java.util.Objects;

public final class CompareQrOnly {
    private static int frames, decoded;
    private static void compare(String payload,double rotate,double squeeze,double perspective,int black,int white,int noise) throws Exception {
        int w=Stress015.W,h=Stress015.H;
        ReferenceQr019 base=new ReferenceQr019();
        QrDecode fast=new QrDecode();
        ByteBuffer[] images=new ByteBuffer[6];
        for(int i=0;i<6;i++)images[i]=Stress015.frame(payload,rotate,squeeze,perspective,black,white,noise,777+i);
        for(int i=0;i<36;i++) {
            ByteBuffer img=images[(i+i/6)%6];
            String oldValue=base.read(img,w,h,w,1), newValue=fast.read(img,w,h,w,1);
            if (!Objects.equals(oldValue,newValue))
                throw new AssertionError("Decoder mismatch at "+w+"x"+h+", case frame "+i);
            if (oldValue!=null) {
                String expected=payload!=null&&payload.startsWith("big:")?payload.substring(4):payload;
                if (!Objects.equals(oldValue,expected)) throw new AssertionError("Unexpected decoded value");
                decoded++;
            }
            frames++;
        }
    }
    public static void main(String[] args) throws Exception {
        String q=Stress015.CODE,d=Stress015.DENSE;
        compare(q,0,1,0,18,230,3);
        compare(q,0,1,0,235,12,2);
        compare(q,0,1,0,20,34,4);
        compare(q,0,1,0,19,38,8);
        compare(q,.13,.82,.10,24,214,3);
        compare(q,.48,1,0,24,214,3);
        compare(q,0,.78,.22,24,214,3);
        compare(q,.28,.60,.52,24,214,3);
        compare(q,.10,.37,.62,24,210,3);
        compare(q,.07,.27,.50,22,210,3);
        compare(q,.12,.47,.55,18,34,5);
        compare(d,.10,.49,.47,18,200,3);
        compare(d,.21,.49,.47,18,36,5);
        compare("big:"+d,.21,.49,.47,18,36,5);
        compare(null,0,1,0,20,28,5);
        System.out.printf("%dx%d: exact same payload or miss on all %d frames; %d decoded.%n", Stress015.W, Stress015.H, frames, decoded);
    }
}
