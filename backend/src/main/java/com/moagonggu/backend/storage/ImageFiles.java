package com.moagonggu.backend.storage;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
public final class ImageFiles {
    public record Format(String extension,String mime) {}
    private static void invalid() { throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Valid JPG, PNG or WEBP up to 5MB required"); }
    public static Format validate(byte[] data) {
        if (data.length==0 || data.length>5*1024*1024) invalid();
        if (data.length>20 && new String(data,0,4,StandardCharsets.US_ASCII).equals("RIFF") && new String(data,8,4,StandardCharsets.US_ASCII).equals("WEBP")) {
            long size=Integer.toUnsignedLong(ByteBuffer.wrap(data,4,4).order(ByteOrder.LITTLE_ENDIAN).getInt());
            if (size!=data.length-8) invalid();
            boolean image=false; int position=12;
            while(position+8<=data.length) {
                String chunk=new String(data,position,4,StandardCharsets.US_ASCII);
                long length=Integer.toUnsignedLong(ByteBuffer.wrap(data,position+4,4).order(ByteOrder.LITTLE_ENDIAN).getInt());
                if(length>data.length-position-8) invalid();
                int p=position+8;
                if(chunk.equals("VP8 ")) {
                    if(length<10 || (data[p]&1)!=0 || data[p+3]!=(byte)0x9d || data[p+4]!=1 || data[p+5]!=0x2a) invalid();
                    int width=((data[p+6]&255)|((data[p+7]&255)<<8))&0x3fff;
                    int height=((data[p+8]&255)|((data[p+9]&255)<<8))&0x3fff;
                    pixels(width,height); image=true;
                } else if(chunk.equals("VP8L")) {
                    if(length<6 || data[p]!=0x2f || (data[p+4]&0xe0)!=0) invalid();
                    int bits=ByteBuffer.wrap(data,p+1,4).order(ByteOrder.LITTLE_ENDIAN).getInt();
                    pixels((bits&0x3fff)+1,((bits>>>14)&0x3fff)+1); image=true;
                } else if(chunk.equals("ANIM") || chunk.equals("ANMF")) invalid(); // Static product images only.
                position+=8+(int)length+((int)length&1);
            }
            if(!image || position!=data.length) invalid();
            decode(data);
            return new Format("webp","image/webp");
        }
        boolean png=data.length>8 && data[0]==(byte)137 && data[1]==80 && data[2]==78 && data[3]==71 && data[4]==13 && data[5]==10 && data[6]==26 && data[7]==10;
        boolean jpg=data.length>3 && data[0]==(byte)255 && data[1]==(byte)216 && data[2]==(byte)255;
        if(!png && !jpg) invalid();
        decode(data);
        return png ? new Format("png","image/png") : new Format("jpg","image/jpeg");
    }
    private static void decode(byte[] data) {
        try(var input=ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            var readers=ImageIO.getImageReaders(input); if(!readers.hasNext()) { invalid(); }
            var reader=readers.next();
            try { reader.setInput(input); pixels(reader.getWidth(0),reader.getHeight(0)); if(reader.read(0)==null) invalid(); }
            finally { reader.dispose(); }
        } catch(IOException | RuntimeException e) { invalid(); }
    }
    private static void pixels(int width,int height) { if(width<1 || height<1 || (long)width*height>20_000_000) invalid(); }
}
