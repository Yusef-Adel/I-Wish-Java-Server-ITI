package iti.iwish.server.features.gifts;

import iti.iwish.server.common.http.ApiException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Bounded nonfragmented H.264/AAC MP4 structural validation, not a decoder or transcoder. */
public final class Mp4Validator {
    private record Box(String type,int start,int payload,int end) {}
    private final ByteBuffer bytes;
    private final List<Box> data;
    private Mp4Validator(byte[] raw) {
        bytes=ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN);
        data=boxes(0,raw.length).stream().filter(b->b.type.equals("mdat")).toList();
    }
    public static int validate(Path file) throws IOException {
        long length=Files.size(file);
        if(length<32||length>GiftsService.MAX_VIDEO_BYTES)throw invalid();
        try{return new Mp4Validator(Files.readAllBytes(file)).validate();}
        catch(IndexOutOfBoundsException|ArithmeticException error){throw invalid();}
    }
    private int validate() {
        var top=boxes(0,bytes.limit());
        Box ftyp=one(top,"ftyp"),moov=one(top,"moov");
        if(ftyp.end-ftyp.payload<8||data.isEmpty()||data.stream().anyMatch(b->b.end-b.payload<1))throw invalid();
        boolean brand=false;
        for(int p=ftyp.payload;p+4<=ftyp.end;p+=4) if(p!=ftyp.payload+4&&List.of("isom","iso2","avc1","mp41","mp42").contains(text(p)))brand=true;
        if(!brand)throw invalid();
        var movie=children(moov);
        if(movie.stream().anyMatch(b->b.type.equals("mvex")))throw invalid();
        double duration=duration(one(movie,"mvhd"));
        int videoCount=0,trackCount=0;
        for(Box track:movie)if(track.type.equals("trak")) {
            if(++trackCount>3)throw invalid();
            var media=children(one(children(track),"mdia"));
            duration=Math.max(duration,duration(one(media,"mdhd")));
            Box handler=one(media,"hdlr");
            require(handler,12);
            String type=text(handler.payload+8);
            if(!type.equals("vide")&&!type.equals("soun"))throw invalid();
            if(type.equals("vide")&&++videoCount>1)throw invalid();
            var minf=children(one(media,"minf"));
            validateReferences(one(children(one(minf,"dinf")),"dref"));
            validateSamples(children(one(minf,"stbl")),type.equals("vide"),one(media,"mdhd"));
        }
        if(videoCount!=1||duration<=0||duration>60)throw invalid();
        return (int)Math.ceil(duration);
    }
    private double duration(Box b) {
        require(b,4);
        int version=Byte.toUnsignedInt(bytes.get(b.payload));
        if(version!=0&&version!=1)throw invalid();
        int offset=b.payload+(version==0?12:20);
        if(offset+(version==0?8:12)>b.end)throw invalid();
        long scale=u32(offset),ticks=version==0?u32(offset+4):bytes.getLong(offset+4);
        if(scale<1||scale>Integer.MAX_VALUE||ticks<1||ticks/(double)scale>60)throw invalid();
        return ticks/(double)scale;
    }
    private void validateReferences(Box dref) {
        require(dref,8);
        if(u32(dref.payload+4)!=1)throw invalid();
        var refs=boxes(dref.payload+8,dref.end);Box ref=one(refs,"url ");
        if(refs.size()!=1||ref.end-ref.payload!=4||(bytes.getInt(ref.payload)&0xffffff)!=1)throw invalid();
    }
    private void validateSamples(List<Box> table,boolean video,Box mediaHeader) {
        Box stsd=one(table,"stsd");require(stsd,8);
        if(u32(stsd.payload+4)!=1)throw invalid();
        var entries=boxes(stsd.payload+8,stsd.end);if(entries.size()!=1)throw invalid();
        Box entry=entries.getFirst();require(entry,8);
        if(Short.toUnsignedInt(bytes.getShort(entry.payload+6))!=1)throw invalid();
        if(video) {
            if(!entry.type.equals("avc1")||entry.end-entry.payload<78)throw invalid();
            int width=Short.toUnsignedInt(bytes.getShort(entry.payload+24)),height=Short.toUnsignedInt(bytes.getShort(entry.payload+26));
            if(width<1||height<1||width>4096||height>4096)throw invalid();
            Box config=one(boxes(entry.payload+78,entry.end),"avcC");require(config,7);
            if(bytes.get(config.payload)!=1||!List.of(66,77,100).contains(Byte.toUnsignedInt(bytes.get(config.payload+1)))
                    ||(bytes.get(config.payload+4)&3)!=3)throw invalid();
            int p=config.payload+6,count=bytes.get(config.payload+5)&31;
            if(count<1)throw invalid();
            p=parameterSets(config,p,count,7);
            if(p>=config.end)throw invalid();
            count=Byte.toUnsignedInt(bytes.get(p++));if(count<1)throw invalid();parameterSets(config,p,count,8);
        } else {
            if(!entry.type.equals("mp4a")||entry.end-entry.payload<28)throw invalid();
            Box esds=one(boxes(entry.payload+28,entry.end),"esds");validateAudioConfig(esds);
        }
        Box sizes=one(table,"stsz");require(sizes,12);
        long fixed=u32(sizes.payload+4),sampleCount=u32(sizes.payload+8);
        if(sampleCount<1||sampleCount>1_000_000||fixed>bytes.limit())throw invalid();
        if(fixed==0&&(long)sizes.payload+12+sampleCount*4!=sizes.end)throw invalid();
        if(fixed!=0&&sizes.payload+12!=sizes.end)throw invalid();
        Box stts=one(table,"stts");require(stts,8);long timeCount=u32(stts.payload+4),total=0,ticks=0;
        if(timeCount<1||(long)stts.payload+8+timeCount*8!=stts.end)throw invalid();
        for(int p=stts.payload+8;p<stts.end;p+=8){if(u32(p)<1||u32(p+4)<1)throw invalid();total=Math.addExact(total,u32(p));ticks=Math.addExact(ticks,Math.multiplyExact(u32(p),u32(p+4)));}
        int scaleOffset=mediaHeader.payload+(bytes.get(mediaHeader.payload)==0?12:20);
        if(total!=sampleCount||ticks/(double)u32(scaleOffset)>60)throw invalid();
        Box chunks=table.stream().filter(b->b.type.equals("stco")||b.type.equals("co64")).reduce((a,b)->{throw invalid();}).orElseThrow(Mp4Validator::invalid);
        require(chunks,8);long chunkCount=u32(chunks.payload+4);int stride=chunks.type.equals("stco")?4:8;
        if(chunkCount<1||(long)chunks.payload+8+chunkCount*stride!=chunks.end)throw invalid();
        Box mapping=one(table,"stsc");require(mapping,8);long maps=u32(mapping.payload+4);
        if(maps<1||(long)mapping.payload+8+maps*12!=mapping.end)throw invalid();
        long previous=0;for(int p=mapping.payload+8;p<mapping.end;p+=12){long first=u32(p);if(first<=previous||first>chunkCount||u32(p+4)<1||u32(p+8)!=1)throw invalid();previous=first;}
        if(u32(mapping.payload+8)!=1)throw invalid();
        long sample=0;int map=mapping.payload+8;boolean vcl=false;
        for(int chunk=1;chunk<=chunkCount;chunk++) {
            if(map+12<mapping.end&&u32(map+12)==chunk)map+=12;
            long perChunk=u32(map+4);if(sample+perChunk>sampleCount)throw invalid();
            int off=chunks.payload+8+(chunk-1)*stride;
            long position=stride==4?u32(off):bytes.getLong(off);
            for(int n=0;n<perChunk;n++,sample++) {
                long size=fixed==0?u32(sizes.payload+12+(int)sample*4):fixed;
                if(size<1||position<0||position+size>bytes.limit()||!inData(position,size))throw invalid();
                if(video)vcl|=nalSample((int)position,(int)(position+size));
                position+=size;
            }
        }
        if(sample!=sampleCount||video&&!vcl)throw invalid();
    }
    private void validateAudioConfig(Box esds) {
        require(esds,8);
        int[] es=descriptor(esds.payload+4,esds.end,3);
        if(es[0]+3>es[1]||bytes.get(es[0]+2)!=0)throw invalid();
        int[] decoder=descriptor(es[0]+3,es[1],4);
        if(decoder[0]+13>decoder[1]||Byte.toUnsignedInt(bytes.get(decoder[0]))!=0x40
                ||((bytes.get(decoder[0]+1)&0xfc)>>2)!=5)throw invalid();
        int[] config=descriptor(decoder[0]+13,decoder[1],5);
        if(config[0]+2>config[1])throw invalid();
        int first=Byte.toUnsignedInt(bytes.get(config[0])),second=Byte.toUnsignedInt(bytes.get(config[0]+1));
        int object=first>>3,frequency=((first&7)<<1)|(second>>7),channels=(second>>3)&15;
        if(object!=2||frequency>12||channels<1||channels>2)throw invalid();
    }
    private int[] descriptor(int p,int end,int tag) {
        if(p>=end||Byte.toUnsignedInt(bytes.get(p++))!=tag)throw invalid();
        int length=0,count=0,next;
        do{if(p>=end||++count>4)throw invalid();next=Byte.toUnsignedInt(bytes.get(p++));length=(length<<7)|(next&127);}while((next&128)!=0);
        if(length<1||length>end-p)throw invalid();return new int[]{p,p+length};
    }
    private int parameterSets(Box box,int p,int count,int type) {
        for(int i=0;i<count;i++) {
            if(p+2>box.end)throw invalid();int size=Short.toUnsignedInt(bytes.getShort(p));p+=2;
            if(size<1||p+size>box.end||(bytes.get(p)&31)!=type)throw invalid();p+=size;
        }
        return p;
    }
    private boolean nalSample(int start,int end) {
        boolean vcl=false;int p=start;
        while(p<end) {
            if(p+4>end)throw invalid();long len=u32(p);p+=4;
            if(len<1||len>end-p)throw invalid();int type=bytes.get(p)&31;
            if((bytes.get(p)&128)!=0||!List.of(1,5,6,7,8,9,10,11,12).contains(type))throw invalid();
            vcl|=type==1||type==5;p+=(int)len;
        }
        return vcl;
    }
    private boolean inData(long start,long size){return data.stream().anyMatch(b->start>=b.payload&&start+size<=b.end);}
    private List<Box> children(Box b){return boxes(b.payload,b.end);}
    private List<Box> boxes(int start,int end) {
        List<Box> result=new ArrayList<>();int p=start;
        while(p<end) {
            if(p+8>end||result.size()>10000)throw invalid();long size=u32(p);int header=8;
            if(size==1){if(p+16>end)throw invalid();size=bytes.getLong(p+8);header=16;}
            if(size<header||size>end-p)throw invalid();
            result.add(new Box(text(p+4),p,p+header,p+(int)size));p+=(int)size;
        }
        return result;
    }
    private static Box one(List<Box> list,String type){return list.stream().filter(b->b.type.equals(type)).reduce((a,b)->{throw invalid();}).orElseThrow(Mp4Validator::invalid);}
    private long u32(int p){return Integer.toUnsignedLong(bytes.getInt(p));}
    private String text(int p){byte[] chars=new byte[4];for(int i=0;i<4;i++)chars[i]=bytes.get(p+i);return new String(chars,StandardCharsets.ISO_8859_1);}
    private static void require(Box b,int length){if(b.end-b.payload<length)throw invalid();}
    private static ApiException invalid(){return new ApiException(400,"INVALID_VIDEO","Use a nonfragmented H.264/AAC MP4 video, with a positive duration up to 60 seconds, up to 4096 pixels per side.");}
}
