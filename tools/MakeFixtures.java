import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
import javax.imageio.*;
import javax.imageio.stream.FileImageOutputStream;

/**
 * Self-contained deterministic test assets. Run via java tools/MakeFixtures.java.
 * Drawings and layout are original. No external photos or font files are embedded.
 */
public final class MakeFixtures {
    static Path dir = Path.of("app/src/androidTest/assets/fixtures");
    static final Color[] PATCH = {Color.RED,Color.GREEN,Color.BLUE,Color.YELLOW};
    static Graphics2D paint(BufferedImage image) {
        var g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }
    static void save(String name, BufferedImage image) throws Exception {
        ImageIO.write(image,name.endsWith("jpg")?"JPEG":"PNG",dir.resolve(name).toFile());
    }
    static BufferedImage landscape(int width,int height) {
        var b=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        var g=paint(b);
        g.scale(width/1200.0,height/900.0);
        g.setPaint(new GradientPaint(0,0,new Color(0x4fa7c3),100,570,new Color(0xffdfaa)));
        g.fillRect(0,0,1200,900);
        g.setColor(new Color(0xfff4cc));g.fillOval(815,120,188,188);
        int[] cols={0x8b9eab,0x48798b,0x185265,0x10394a};
        for(int j=0;j<4;j++) {
            var path=new Path2D.Double();
            path.moveTo(0,900);
            for(int i=-1;i<30;i++) {
                double x=i*52, y=390+52*j+Math.sin(j+0.01*x)*53+Math.cos(j+.024*x)*20;
                path.lineTo(x,y);
            }
            path.lineTo(1200,900);
            path.closePath();g.setColor(new Color(cols[j]));g.fill(path);
        }
        g.setPaint(new GradientPaint(0,540,new Color(0x97d6cd),0,900,new Color(0x145772)));
        g.fillRect(0,565,1200,335);
        var rand=new Random(479);
        for(int i=0;i<680;i++) {
            int y=568+rand.nextInt(330),x=rand.nextInt(1200);
            g.setColor(new Color(255,255,255,rand.nextInt(90)+10));
            g.fillRoundRect(x,y,rand.nextInt(100)+3,rand.nextInt(4)+1,3,3);
        }
        g.setColor(new Color(0x163846));
        g.fillPolygon(new int[]{0,493,420,210,0},new int[]{891,688,658,606,598},5);
        g.fillRect(0,790,216,110);
        for(int i=0;i<30;i++){
            int x=rand.nextInt(360),h=rand.nextInt(270)+75, bottom=680+rand.nextInt(40);
            if(x>195) h/=2;
            g.setColor(new Color(0x103b44));
            for(int j=0;j<4;j++){
                int y=bottom-h+j*h/7,w=h*(j+2)/25;
                g.fillPolygon(new int[]{x-w,x,x+w},new int[]{y+h/2,y,y+h/2},3);
            }
        }
        g.setColor(new Color(0x092938));g.fillPolygon(new int[]{0,450,710,0},new int[]{714,724,900,900},4);
        g.setColor(new Color(0xe16136));g.fillPolygon(new int[]{788,990,946,820},new int[]{746,746,785,785},4);
        g.setColor(new Color(0xfff9df));g.fillPolygon(new int[]{876,876,770},new int[]{488,731,731},3);
        g.setColor(new Color(0xffb964));g.fillPolygon(new int[]{891,891,1007},new int[]{520,731,731},3);
        g.dispose();
        return b;
    }
    static byte[] segment(byte[] jpg, int marker, byte[] bytes) throws IOException {
        var out=new ByteArrayOutputStream();
        var data=new DataOutputStream(out);
        data.writeShort(0xffd8);data.writeShort(marker);data.writeShort(bytes.length+2);data.write(bytes);
        data.write(jpg,2,jpg.length-2);
        return out.toByteArray();
    }
    static byte[] chunk(String tag, byte[] body) throws Exception {
        var out=new ByteArrayOutputStream();var data=new DataOutputStream(out);
        var type=tag.getBytes(StandardCharsets.US_ASCII);
        data.writeInt(body.length);data.write(type);data.write(body);
        var crc=new CRC32();crc.update(type);crc.update(body);data.writeInt((int)crc.getValue());
        return out.toByteArray();
    }
    static void pngInsert(String filename, byte[] bytes) throws Exception {
        byte[] png=Files.readAllBytes(dir.resolve("alpha.png"));
        var out=new ByteArrayOutputStream();out.write(png,0,33);
        out.write(bytes);out.write(png,33,png.length-33);Files.write(dir.resolve(filename),out.toByteArray());
    }
    public static void main(String[] args) throws Exception {
        Files.createDirectories(dir);
        save("lake-12mp.jpg",landscape(4000,3000));
        save("lake-48mp.jpg",landscape(8000,6000));
        save("panorama.jpg",landscape(15000,900));
        var photo=landscape(1200,900);
        var writer=ImageIO.getImageWritersByFormatName("jpeg").next();
        var options=writer.getDefaultWriteParam();options.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
        try(var file=new FileImageOutputStream(dir.resolve("progressive.jpg").toFile())) {
            writer.setOutput(file);writer.write(null,new IIOImage(photo,null,null),options);
        } finally {writer.dispose();}
        var b=new BufferedImage(240,160,BufferedImage.TYPE_INT_RGB);
        var g=paint(b);
        for (int i=0;i<4;i++) {g.setColor(PATCH[i]);g.fillRect(120*(i%2),80*(i/2),120,80);}
        g.dispose();
        var jpg=new ByteArrayOutputStream();ImageIO.write(b,"JPEG",jpg);
        for(int i=1;i<=8;i++){
            byte[] meta=HexFormat.of().parseHex("45786966000049492a0008000000010012010300010000000000000000000000");
            meta[24]=(byte)i;
            Files.write(dir.resolve("exif-"+i+".jpg"),segment(jpg.toByteArray(),0xffe1,meta));
        }
        Files.write(dir.resolve("truncated.jpg"),Arrays.copyOf(jpg.toByteArray(),800));
        Files.write(dir.resolve("gainmap-marker.jpg"),segment(jpg.toByteArray(),0xffe1,
            "http://ns.adobe.com/xap/1.0/\0<x:xmpmeta xmlns:hdrgm='http://ns.adobe.com/hdr-gain-map/1.0/' hdrgm:Version='1.0'/>".getBytes(StandardCharsets.UTF_8)));
        var alpha=new BufferedImage(400,300,BufferedImage.TYPE_INT_ARGB);
        g=paint(alpha);g.setColor(new Color(255,0,0,128));g.fillOval(50,30,180,180);
        g.setColor(new Color(20,220,250));g.fillRoundRect(220,50,150,190,32,32);
        g.dispose();save("alpha.png",alpha);
        pngInsert("animation-marker.png",chunk("acTL",new byte[]{0,0,0,2,0,0,0,0}));
        pngInsert("hdr-pq-marker.png",chunk("cICP",new byte[]{9,16,0,1}));
        Files.write(dir.resolve("animated-flag.webp"),HexFormat.of().parseHex("524946461600000057454250565038580a00000002000000000000000000"));
        Files.write(dir.resolve("motion.gif"),Base64.getDecoder().decode(
            "R0lGODlhAQABAPAAAP8AAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQACgAAACwAAAAAAQABAAACAkQBACH5BAAKAAAALAAAAAABAAEAAAICRAEAOw=="));
        var screen=new BufferedImage(1080,2160,BufferedImage.TYPE_INT_RGB);
        g=paint(screen);g.setColor(new Color(0xf8f5ef));g.fillRect(0,0,1080,2160);
        g.setColor(new Color(0x143545));g.setFont(new Font("SansSerif",1,64));g.drawString("Travel notes",64,132);
        g.setFont(new Font("SansSerif",0,45));g.drawString("رحلة إلى البحيرة  •  2026",64,215);
        for(int i=0;i<14;i++) {
            g.setColor(new Color(0xded6c8));g.fillRect(64,310+i*125,940,2);
            g.setColor(new Color(0x186c75));g.drawString(String.format("%02d",i+1),64,380+i*125);
            g.setColor(new Color(0x233442));g.drawString(i%2==0?"Picnic by the lake • 10:45":"مرحبا بالعالم  —  Lake 12",190,380+i*125);
        }
        g.dispose();save("screen.png",screen);
    }
}
