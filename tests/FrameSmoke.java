package jp.poteto.hyperscan;

import java.nio.ByteBuffer;
import java.util.Arrays;

public final class FrameSmoke {
    static int checks;
    static void check(boolean good) {
        if (!good) throw new AssertionError("Frame check " + (checks + 1));
        checks++;
    }
    public static void main(String[] args) {
        byte[] out = new byte[6], expected = {1,2,3,4,5,6};
        check(FramePolicy.copyY(ByteBuffer.wrap(expected),out,3,2,3,1));
        check(Arrays.equals(out,expected));
        ByteBuffer padded = ByteBuffer.allocateDirect(12);
        padded.put(new byte[]{9,9,1,2,3,0,0,4,5,6,9,9}).position(2).limit(10);
        check(FramePolicy.copyY(padded,out,3,2,5,1));
        check(Arrays.equals(out,expected));
        check(padded.position()==2 && padded.limit()==10);
        ByteBuffer interleaved=ByteBuffer.wrap(new byte[]{0,1,0,2,0,3,0,4,0,5,0,6});
        interleaved.position(1);
        check(FramePolicy.copyY(interleaved,out,3,2,6,2));
        check(Arrays.equals(out,expected));
        check(interleaved.position()==1);
        check(!FramePolicy.copyY(padded,out,3,2,6,1));
        check(!FramePolicy.copyY(padded,out,3,2,2,1));
        check(!FramePolicy.copyY(padded,out,3,2,5,0));
        check(!FramePolicy.copyY(padded,out,3,3,5,1));
        check(!FramePolicy.copyY(padded,out,Integer.MAX_VALUE,2,Integer.MAX_VALUE,Integer.MAX_VALUE));
        check(FramePolicy.wideAttempt(0) && !FramePolicy.wideAttempt(1) &&
                !FramePolicy.wideAttempt(2) && FramePolicy.wideAttempt(3));
        System.out.println(checks+" host frame checks passed");
    }
}
