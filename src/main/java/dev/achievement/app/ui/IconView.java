package dev.achievement.app.ui;

import dev.achievement.app.domain.AchievementIcon;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.image.*;
import java.io.ByteArrayInputStream;
import java.lang.ref.WeakReference;
import java.util.*;

final class IconView {
    private static final Map<String,WeakReference<Image>> images = new WeakHashMap<>();
    private IconView() {}

    static Node show(String value, double size, Node fallback) {
        if (value == null || value.isEmpty()) return fallback;
        String symbol = AchievementIcon.PRESETS.get(value);
        if (symbol != null) {
            var badge = new Label(symbol);
            badge.setAlignment(javafx.geometry.Pos.CENTER);
            badge.setMinSize(size,size);
            badge.setPrefSize(size,size);
            badge.setMaxSize(size,size);
            badge.setStyle("-fx-background-color:#d9eee5;-fx-background-radius:100;-fx-text-fill:#24665c;-fx-font-size:"+Math.round(size*.62)+"px;");
            return badge;
        }
        var cached = images.get(value);
        Image image = cached == null ? null : cached.get();
        if (image == null) {
            byte[] data = Base64.getDecoder().decode(value.substring(6));
            image = new Image(new ByteArrayInputStream(data),80,80,true,true);
            if (image.isError()) return fallback;
            images.put(value,new WeakReference<>(image));
        }
        var view = new ImageView(image);
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setPreserveRatio(true);
        return view;
    }
}
