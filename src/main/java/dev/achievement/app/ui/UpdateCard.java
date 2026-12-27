package dev.achievement.app.ui;

import dev.achievement.app.DesktopSettings;
import dev.achievement.app.service.AppUpdate;
import java.nio.file.Path;
import javafx.animation.*;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.util.Duration;

final class UpdateCard extends VBox {
    private final Stage owner;
    private final DesktopSettings preferences;
    private final Runnable exit;
    private final Label status=new Label();
    private final CheckBox auto=new CheckBox("启动时和运行期间自动检查");
    private final Button check=new Button("检查更新");
    private final Button install=new Button("下载并安装");
    private AppUpdate.Release available;
    private boolean busy;

    UpdateCard(Stage owner,DesktopSettings preferences,Runnable exit){
        super(8);
        this.owner=owner;this.preferences=preferences;this.exit=exit;
        getStyleClass().add("settings-card");
        var heading=new Label("应用更新");heading.getStyleClass().add("settings-section");
        status.setWrapText(true);status.getStyleClass().add("settings-body");
        status.visibleProperty().bind(status.textProperty().isNotEmpty());
        status.managedProperty().bind(status.visibleProperty());
        auto.setSelected(preferences.autoUpdateEnabled());
        auto.setOnAction(e->{
            try{preferences.setAutoUpdate(auto.isSelected());if(auto.isSelected()) check(false);}
            catch(Exception ex){auto.setSelected(preferences.autoUpdateEnabled());status.setText("无法保存设置："+ex.getMessage());}
        });
        install.setVisible(false);install.managedProperty().bind(install.visibleProperty());
        install.setOnAction(e->offerInstall());check.setOnAction(e->check(false));
        getChildren().addAll(heading,status,auto,new HBox(8,check,install));
    }

    void start(){
        if(auto.isSelected()) check(true);
        var timer=new Timeline(new KeyFrame(Duration.hours(12),e->{if(auto.isSelected()) check(true);}));
        timer.setCycleCount(Animation.INDEFINITE);timer.play();
    }

    private void activity(boolean running){
        busy=running;check.setDisable(running);install.setDisable(running);
    }
    private void check(boolean automatic){
        if(busy) return;
        activity(true);available=null;install.setVisible(false);status.setText("正在检查 GitHub 更新…");
        Thread.startVirtualThread(()->{
            try{
                var release=AppUpdate.check();
                Platform.runLater(()->{
                    activity(false);
                    if(!AppUpdate.newer(release.version(),AppUpdate.VERSION)){
                        status.setText("已是最新版本");return;
                    }
                    available=release;install.setVisible(true);
                    status.setText("发现新版本 "+release.version());
                    if(automatic && auto.isSelected() && owner.isShowing() && owner.isFocused()) offerInstall();
                });
            }catch(Exception ex){failed("检查失败",ex);}
        });
    }

    private void offerInstall(){
        var release=available;
        if(busy || release==null) return;
        if(!UiDialogs.confirm(owner,"应用更新","安装 "+release.version(),
                "将下载并校验 MSI（约 "+Math.ceilDiv(release.size(),1048576L)+" MiB），随后退出程序并打开 Windows 安装向导。免安装版也会转为安装版。","下载并安装")) return;
        activity(true);status.setText("正在下载安装包…");
        Thread.startVirtualThread(()->{
            try{
                Path file=AppUpdate.download(release,preferences.updateCache(),percent->
                        Platform.runLater(()->status.setText("正在下载 "+release.version()+" · "+percent+"%")));
                Platform.runLater(()->{
                    try{
                        Path installer=Path.of(System.getenv("SystemRoot"),"System32","msiexec.exe");
                        new ProcessBuilder(installer.toString(),"/i",file.toAbsolutePath().toString(),"/norestart").start();
                        exit.run();
                    }catch(Exception ex){failed("无法启动安装向导",ex);}
                });
            }catch(Exception ex){failed("下载失败",ex);}
        });
    }
    private void failed(String message,Exception ex){
        Platform.runLater(()->{activity(false);status.setText(message+"："+ex.getMessage());});
    }
}
