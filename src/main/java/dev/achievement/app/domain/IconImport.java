package dev.achievement.app.domain;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.*;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.*;
import org.w3c.dom.Node;

/** An open source image. Crop coordinates always refer to the original logical canvas. */
public final class IconImport implements AutoCloseable {
    private final ImageInputStream input;
    private final ImageReader reader;
    private final boolean gif;
    private final int frames;
    public final int width, height;

    public IconImport(Path path) throws IOException {
        if (Files.size(path)>64L*1024*1024) throw new IOException("源文件超过 64 MiB");
        input=new FileImageInputStream(path.toFile());
        var readers=ImageIO.getImageReaders(input);
        if(!readers.hasNext()){input.close();throw new IOException("无法识别图片");}
        reader=readers.next();
        try {
            reader.setInput(input);
            String format=reader.getFormatName().toLowerCase(Locale.ROOT);
            if(!Set.of("gif","png","jpeg").contains(format)) throw new IOException("仅支持 PNG、JPEG 和 GIF");
            gif=format.equals("gif");
            if(gif){
                var screen=child(reader.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0"),"LogicalScreenDescriptor");
                width=integer(screen,"logicalScreenWidth"); height=integer(screen,"logicalScreenHeight");
            } else {width=reader.getWidth(0); height=reader.getHeight(0);}
            frames=gif?reader.getNumImages(true):1;
            if(width<1 || height<1 || (long)width*height>64000000 || frames<1 || frames>250
                    || gif && (long)width*height*frames>350000000)
                throw new IOException("源图像素或 GIF 帧数过多");
        } catch(IOException | RuntimeException ex){close();throw ex;}
    }
    private static Node child(Node node,String name){
        for(Node n=node.getFirstChild();n!=null;n=n.getNextSibling()) if(name.equals(n.getNodeName())) return n;
        return null;
    }
    private static int integer(Node n,String key){return Integer.parseInt(n.getAttributes().getNamedItem(key).getNodeValue());}
    public Rectangle full(){return new Rectangle(0,0,width,height);}
    public BufferedImage preview() throws IOException {return render(full(),520,360,false);}
    public String encode(Rectangle crop) throws IOException {
        if(crop.isEmpty() || !full().contains(crop)) throw new IOException("请在图片范围内框选");
        var out=new ByteArrayOutputStream();
        double ratio=Math.min(1,Math.max(1600.0/Math.max(crop.width,crop.height),720.0/Math.min(crop.width,crop.height)));
        int w=Math.max(1,(int)Math.round(crop.width*ratio)),h=Math.max(1,(int)Math.round(crop.height*ratio));
        if(Math.max(w,h)>8192 || (long)w*h*frames>180000000) throw new IOException("选区过大，请缩小选区或使用较短的动图");
        if(gif && frames>1) writeAnimation(crop,w,h,out);
        else {
            BufferedImage image=render(crop,w,h,true);
            ImageIO.write(image,image.getColorModel().hasAlpha()?"png":"jpeg",out);
        }
        if(out.size()>24*1024*1024) throw new IOException("压缩后仍超过 24 MiB，请缩小选区或缩短动图");
        return "image:"+Base64.getEncoder().encodeToString(out.toByteArray());
    }
    private BufferedImage render(Rectangle crop,int maxW,int maxH,boolean exact) throws IOException {
        double scale=Math.min(1, Math.min(maxW/(double)crop.width,maxH/(double)crop.height));
        int w=exact?maxW:Math.max(1,(int)Math.round(crop.width*scale));
        int h=exact?maxH:Math.max(1,(int)Math.round(crop.height*scale));
        if(gif){
            var canvas=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
            var desc=child(metadata(0),"ImageDescriptor");
            var g=canvas.createGraphics();g.drawImage(reader.read(0),integer(desc,"imageLeftPosition"),integer(desc,"imageTopPosition"),null);g.dispose();
            return resize(canvas,crop,w,h);
        }
        var param=reader.getDefaultReadParam();
        param.setSourceRegion(crop);
        int step=Math.max(1,Math.min(crop.width/w,crop.height/h));
        param.setSourceSubsampling(step,step,0,0);
        var src=reader.read(0,param);
        return resize(src,new Rectangle(0,0,src.getWidth(),src.getHeight()),w,h);
    }
    private static BufferedImage resize(BufferedImage src,Rectangle crop,int w,int h){
        var dest=new BufferedImage(w,h,src.getColorModel().hasAlpha()?BufferedImage.TYPE_INT_ARGB:BufferedImage.TYPE_INT_RGB);
        var g=dest.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src,0,0,w,h,crop.x,crop.y,crop.x+crop.width,crop.y+crop.height,null);g.dispose();return dest;
    }
    private Node metadata(int i) throws IOException {return reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");}
    private void writeAnimation(Rectangle crop,int w,int h,ByteArrayOutputStream out) throws IOException {
        var writer=ImageIO.getImageWritersByFormatName("gif").next();
        var canvas=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        try(var stream=new MemoryCacheImageOutputStream(out)){
            writer.setOutput(stream);writer.prepareWriteSequence(null);
            for(int i=0;i<frames;i++){
                var meta=metadata(i);var d=child(meta,"ImageDescriptor");var ctrl=child(meta,"GraphicControlExtension");
                int x=integer(d,"imageLeftPosition"),y=integer(d,"imageTopPosition");
                int fw=integer(d,"imageWidth"),fh=integer(d,"imageHeight");
                if((long)x+fw>width || (long)y+fh>height) throw new IOException("GIF 帧超出画布范围");
                String disposal=ctrl==null?"none":ctrl.getAttributes().getNamedItem("disposalMethod").getNodeValue();
                var previous=disposal.equals("restoreToPrevious")?canvas.getData(new Rectangle(x,y,fw,fh)):null;
                var g=canvas.createGraphics();g.drawImage(reader.read(i),x,y,null);g.dispose();
                var frame=resize(canvas,crop,w,h);
                var param=writer.getDefaultWriteParam();
                var m=writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(frame),param);
                var root=(IIOMetadataNode)m.getAsTree("javax_imageio_gif_image_1.0");
                var control=(IIOMetadataNode)child(root,"GraphicControlExtension");
                if(control==null){control=new IIOMetadataNode("GraphicControlExtension");root.appendChild(control);}
                control.setAttribute("disposalMethod","restoreToBackgroundColor");
                control.setAttribute("userInputFlag","FALSE");
                control.setAttribute("transparentColorFlag","TRUE");
                control.setAttribute("transparentColorIndex","0");
                control.setAttribute("delayTime",String.valueOf(ctrl==null?0:integer(ctrl,"delayTime")));
                var extensions=child(meta,"ApplicationExtensions");
                if(extensions!=null) root.appendChild(extensions);
                m.setFromTree("javax_imageio_gif_image_1.0",root);
                writer.writeToSequence(new IIOImage(frame,null,m),param);
                if(previous!=null) canvas.setData(previous);
                else if(disposal.equals("restoreToBackgroundColor")){
                    var clear=canvas.createGraphics();clear.setComposite(AlphaComposite.Clear);clear.fillRect(x,y,fw,fh);clear.dispose();
                }
                if(stream.getStreamPosition()>24L*1024*1024) throw new IOException("动图压缩后过大，请缩小选区");
            }
            writer.endWriteSequence();
        } finally {writer.dispose();}
    }
    @Override public void close() throws IOException {reader.dispose();input.close();}
}
