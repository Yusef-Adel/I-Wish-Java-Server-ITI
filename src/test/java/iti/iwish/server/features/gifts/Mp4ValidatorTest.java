package iti.iwish.server.features.gifts;

import iti.iwish.server.common.http.ApiException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class Mp4ValidatorTest {
    @TempDir Path directory;
    private byte[] sample()throws Exception{return getClass().getResourceAsStream("greeting.mp4").readAllBytes();}
    @Test void validatesRealGeneratedH264AacAndRejectsBrokenContainers()throws Exception {
        var file=directory.resolve("clip.mp4");byte[] valid=sample();Files.write(file,valid);
        assertTrue(Mp4Validator.validate(file)>=2);
        for(byte[] malformed:new byte[][]{new byte[0],new byte[40],java.util.Arrays.copyOf(valid,valid.length-1)}) {
            Files.write(file,malformed);assertThrows(ApiException.class,()->Mp4Validator.validate(file));
        }
        for(int size:new int[]{0,1,Integer.MAX_VALUE}) {
            byte[] raw=valid.clone();ByteBuffer.wrap(raw).putInt(0,size);Files.write(file,raw);
            assertThrows(ApiException.class,()->Mp4Validator.validate(file));
        }
    }
    @Test void rejectsLongTrackDurationUnsupportedCodecAndExtremeSampleCounts()throws Exception {
        for(String marker:new String[]{"mvhd","mdhd","avcC","stsz","stco"}) {
            byte[] raw=sample();int at=find(raw,marker);
            assertTrue(at>0);
            var buffer=ByteBuffer.wrap(raw);
            switch(marker) {
                case "mvhd","mdhd" -> buffer.putInt(at+20,Integer.MAX_VALUE);
                case "avcC" -> raw[at+5]=110;
                case "stsz" -> buffer.putInt(at+16,Integer.MAX_VALUE);
                case "stco" -> buffer.putInt(at+8,Integer.MAX_VALUE);
            }
            var file=directory.resolve(marker+".mp4");Files.write(file,raw);
            assertThrows(ApiException.class,()->Mp4Validator.validate(file),marker);
        }
    }
    private int find(byte[] raw,String marker) {
        byte[] pattern=marker.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        for(int p=4;p<=raw.length-4;p++){
            boolean same=true;for(int i=0;i<4;i++)same&=raw[p+i]==pattern[i];if(same)return p;
        }
        return -1;
    }
}
