package dev.achievement.app.ui;

import dev.achievement.app.domain.IconImport;
import java.awt.Rectangle;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import javafx.geometry.Point2D;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.Window;

final class IconCropDialog {
    static Optional<String> choose(Window owner, Path file) throws IOException {
        try (var source=new IconImport(file)) {
            var preview=source.preview();
            int w=preview.getWidth(),h=preview.getHeight();
            var image=new WritableImage(w,h);
            image.getPixelWriter().setPixels(0,0,w,h,PixelFormat.getIntArgbInstance(),
                    preview.getRGB(0,0,w,h,null,0,w),0,w);
            var box=new javafx.scene.shape.Rectangle(w,h);
            box.setStroke(Color.web("#41B79C"));box.setStrokeType(javafx.scene.shape.StrokeType.INSIDE);
            box.setFill(Color.color(.1,.6,.5,.12));box.setMouseTransparent(true);
            var canvas=new Pane(new ImageView(image),box);
            canvas.setMinSize(w,h);canvas.setMaxSize(w,h);canvas.setPrefSize(w,h);
            canvas.setCursor(javafx.scene.Cursor.CROSSHAIR);
            var region=new Rectangle[]{source.full()};
            var status=new Label();
            Runnable refresh=()->{
                var r=region[0];
                box.setX(r.x*(double)w/source.width);box.setY(r.y*(double)h/source.height);
                box.setWidth(r.width*(double)w/source.width);box.setHeight(r.height*(double)h/source.height);
                status.setText("选区  "+r.width+" × "+r.height+" 像素");
            };
            refresh.run();
            var anchor=new Point2D[1];
            canvas.setOnMousePressed(e->{if(e.isPrimaryButtonDown()) anchor[0]=new Point2D(e.getX(),e.getY());});
            canvas.setOnMouseDragged(e->{
                if(anchor[0]==null || !e.isPrimaryButtonDown()) return;
                double x=Math.clamp(e.getX(),0,w), y=Math.clamp(e.getY(),0,h);
                int left=(int)Math.floor(Math.min(x,anchor[0].getX())*source.width/w);
                int top=(int)Math.floor(Math.min(y,anchor[0].getY())*source.height/h);
                int right=(int)Math.ceil(Math.max(x,anchor[0].getX())*source.width/w);
                int bottom=(int)Math.ceil(Math.max(y,anchor[0].getY())*source.height/h);
                if(right>left && bottom>top){region[0]=new Rectangle(left,top,right-left,bottom-top);refresh.run();}
            });
            canvas.setOnMouseReleased(e->anchor[0]=null);
            var reset=new Button("使用整张图片");
            reset.setOnAction(e->{region[0]=source.full();refresh.run();});
            var dialog=new Dialog<ButtonType>();
            dialog.initOwner(owner);dialog.setTitle("框选成就图标");
            var accept=new ButtonType("使用选区",ButtonBar.ButtonData.OK_DONE);
            var pane=dialog.getDialogPane();
            pane.setContent(new VBox(12,new Label("在预览图上拖出选区，或直接使用整张图片。"),canvas,new HBox(14,status,reset)));
            pane.getButtonTypes().addAll(accept,ButtonType.CANCEL);UiDialogs.style(pane);
            return dialog.showAndWait().filter(accept::equals).isPresent()?Optional.of(source.encode(region[0])):Optional.empty();
        }
    }
}
