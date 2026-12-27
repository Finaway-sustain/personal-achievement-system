package dev.achievement.app;
import dev.achievement.app.domain.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.Base64;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class IconImportTest {
    @TempDir Path dir;
    @Test void largePhotoKeepsResolutionAndCropOrigin() throws Exception {
        var src=new BufferedImage(3600,2400,BufferedImage.TYPE_INT_RGB);
        var g=src.createGraphics();g.setColor(Color.BLUE);g.fillRect(1000,500,2000,1125);g.dispose();
        Path file=dir.resolve("photo.bmp.png");ImageIO.write(src,"png",file.toFile());
        try(var importer=new IconImport(file)){
            var value=importer.encode(new Rectangle(1000,500,2000,1125));
            AchievementIcon.validate(value);
            var image=ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(value.substring(6))));
            assertEquals(1600,image.getWidth());assertEquals(900,image.getHeight());
            assertTrue(new Color(image.getRGB(0,0)).getBlue()>230);
        }
    }
    @Test void croppedGifKeepsFramesAndPlaybackDelay() throws Exception {
        var file=dir.resolve("clip.gif");
        try(var in=getClass().getResourceAsStream("/icon-motion.gif")){Files.copy(in,file);}
        try(var source=new IconImport(file)){
            var value=source.encode(new Rectangle(4,4,38,34));AchievementIcon.validate(value);
            var bytes=Base64.getDecoder().decode(value.substring(6));
            try(var input=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){
                var reader=ImageIO.getImageReaders(input).next();
                try{reader.setInput(input);assertEquals(3,reader.getNumImages(true));assertEquals(38,reader.getWidth(0));
                    assertEquals(34,reader.getHeight(0));assertNotEquals(reader.read(0).getRGB(6,19),reader.read(2).getRGB(6,19));
                    var root=(javax.imageio.metadata.IIOMetadataNode)reader.getImageMetadata(1).getAsTree("javax_imageio_gif_image_1.0");
                    assertEquals("20",root.getElementsByTagName("GraphicControlExtension").item(0).getAttributes().getNamedItem("delayTime").getNodeValue());
                }finally{reader.dispose();}
            }
        }
    }
}
