package com.simmeeting;

import com.simmeeting.config.AppConfig;
import com.simmeeting.config.AppPaths;
import com.simmeeting.exception.TeamSimException;
import com.simmeeting.service.AppBootstrap;
import com.simmeeting.service.AppServices;
import com.simmeeting.ui.MainFrame;
import com.simmeeting.ui.Theme;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/**
 * 程序入口。所有业务与界面都在同一个 JVM 进程中运行，不需要外部服务器或数据库。
 */
public final class App {
    private App() {
    }

    public static void main(String[] args) {
        try {
            AppPaths paths = AppPaths.resolve();
            AppConfig config = AppConfig.load(paths.configFile());
            AppServices services = AppBootstrap.create(paths, config);
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    services.voiceService().close();
                } catch (Exception ignored) {
                    // 退出阶段静默清理
                }
            }, "simmeeting-shutdown"));
            SwingUtilities.invokeLater(() -> {
                Theme.install();
                MainFrame frame = new MainFrame(services);
                frame.setVisible(true);
            });
        } catch (TeamSimException e) {
            showFatal(e.getDisplayMessage());
        } catch (IllegalStateException e) {
            showFatal(e.getMessage());
        } catch (Throwable t) {
            showFatal("程序启动失败：发生了未预期错误（" + t.getClass().getSimpleName() + "："
                    + safe(t.getMessage()) + "）。请确认使用 JDK 17 或更高版本运行，并检查 data 目录与 "
                    + "config.properties 是否可读写；也可查看控制台输出定位问题。");
        }
    }

    private static String safe(String value) {
        if (value == null) {
            return "无详细信息";
        }
        String clean = value.replaceAll("\\s+", " ").trim();
        return clean.length() <= 160 ? clean : clean.substring(0, 160) + "…";
    }

    private static void showFatal(String message) {
        String text = message == null || message.isBlank()
                ? "程序启动失败：没有获得错误详情。请使用 JDK 17 或更高版本运行，并检查 data 目录权限。" : message;
        System.err.println("[SimMeeting] " + text);
        try {
            SwingUtilities.invokeAndWait(() -> JOptionPane.showMessageDialog(null, text, "SimMeeting 启动失败",
                    JOptionPane.ERROR_MESSAGE));
        } catch (Throwable ignored) {
            // 无图形环境时已输出到控制台
        }
    }
}
