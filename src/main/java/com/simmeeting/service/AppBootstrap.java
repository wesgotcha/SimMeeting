package com.simmeeting.service;

import com.simmeeting.config.AppConfig;
import com.simmeeting.config.AppPaths;
import com.simmeeting.exception.StorageException;
import com.simmeeting.exception.TeamSimException;
import com.simmeeting.llm.LlmClientFactory;
import com.simmeeting.repository.JsonMeetingRepository;
import com.simmeeting.repository.JsonUserRepository;
import com.simmeeting.repository.MeetingRepository;
import com.simmeeting.repository.UserRepository;
import com.simmeeting.voice.VoiceServiceFactory;

import java.io.IOException;
import java.nio.file.Files;

/**
 * 组合根：创建数据目录、仓储、演示账号、LLM 策略与语音策略。
 */
public final class AppBootstrap {
    private AppBootstrap() {
    }

    public static AppServices create(AppPaths paths, AppConfig config) throws TeamSimException {
        try {
            Files.createDirectories(paths.dataDir());
            Files.createDirectories(paths.meetingsDir());
            Files.createDirectories(paths.voiceDir());
        } catch (IOException e) {
            throw new StorageException("无法创建数据目录：" + paths.dataDir()
                    + "。请检查项目目录写权限（不要放在只读目录或受保护的系统目录），或以有写权限的目录重新启动程序。", e);
        }

        UserRepository userRepository = new JsonUserRepository(paths.usersFile());
        MeetingRepository meetingRepository = new JsonMeetingRepository(paths.meetingsDir());
        RoleService roleService = new RoleService();
        roleService.writeSnapshot(paths.rolesFile());

        AuthService authService = new AuthService(userRepository);
        authService.ensureDemoAccount();

        LlmClientFactory.LlmRuntime llmRuntime = LlmClientFactory.create(config);
        MeetingService meetingService = new MeetingService(llmRuntime.client(), roleService, meetingRepository);
        VoiceServiceFactory.VoiceRuntime voiceRuntime = VoiceServiceFactory.create(config, paths);

        return new AppServices(paths, config, userRepository, meetingRepository, authService, roleService,
                meetingService, llmRuntime, voiceRuntime);
    }
}
