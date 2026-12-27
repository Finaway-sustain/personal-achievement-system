package dev.achievement.app.ui;

enum AppPage {
    HOME("主页"),
    LIBRARY("成就库"),
    SETTINGS("设置");

    private final String label;

    AppPage(String label) {
        this.label = label;
    }

    String label() {
        return label;
    }
}
