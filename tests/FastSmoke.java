package jp.poteto.hyperscan;
import java.nio.ByteBuffer;

public final class FastSmoke {
    private static void check(boolean ok, String desc) { if(!ok)throw new AssertionError(desc); }
    public static void main(String[] args) {
        int w=640,h=480,stride=663,offset=17;
        byte[] plain=new byte[offset+stride*h+13];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)plain[offset+y*stride+x]=(byte)(x*19+y*3);
        var direct=ByteBuffer.allocateDirect(plain.length).put(plain).flip();
        var heap=ByteBuffer.wrap(plain);
        for(ByteBuffer src:new ByteBuffer[]{direct,heap,heap.asReadOnlyBuffer()}){
            src.position(offset);
            var crop=new QuickCrop();
            var buf=crop.sample(src,w,h,stride,1);
            check(buf!=null&&crop.width==120&&crop.height==60,"sample dimensions");
            int left=(w-(crop.width-1)*4)/2,top=(h-(crop.height-1)*4)/2;
            for(int dy=0;dy<crop.height;dy++)for(int dx=0;dx<crop.width;dx++)
                check(buf[dy*crop.width+dx]==plain[offset+(top+dy*4)*stride+left+dx*4],"stride or offset");
            check(src.position()==offset&&src.limit()==plain.length,"unmodified ByteBuffer position/limit");
            src.limit(offset+(h-1)*stride+w-1);
            check(crop.sample(src,w,h,stride,1)==null,"one-short buffer must be rejected");
            check(crop.sample(src,w,h,stride,2)==null,"unsupported pixel stride must use fallback");
        }
        System.out.println("Quarter-resolution sampling passed on padded direct, heap and read-only JVM buffers");
    }
}
