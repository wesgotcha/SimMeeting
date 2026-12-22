package com.simmeeting.service;

import com.simmeeting.config.AppConfig;
import com.simmeeting.config.AppPaths;
import com.simmeeting.llm.LlmClientFactory;
import com.simmeeting.repository.MeetingRepository;
import com.simmeeting.repository.UserRepository;
import com.simmeeting.voice.VoiceService;
import com.simmeeting.voice.VoiceServiceFactory;

/**
 * 应用级服务容器，由 AppBootstrap 一次性装配完成，界面只依赖该容器。
 */
public class AppServices {
    private final AppPaths paths;
    private final AppConfig config;
    private final UserRepository userRepository;
    private final MeetingRepository meetingRepository;
    private final AuthService authService;
    private final RoleService roleService;
    private final MeetingService meetingService;
    private final VoiceService voiceService;
    private final String llmDisplayName;
    private final String llmStatusNote;
    private final boolean llmOnlineConfigured;
    private final String voiceDisplayName;
    private final String voiceStatusNote;
    private final boolean voiceCloudActive;

    AppServices(AppPaths paths, AppConfig config, UserRepository userRepository, MeetingRepository meetingRepository,
                AuthService authService, RoleService roleService, MeetingService meetingService,
                LlmClientFactory.LlmRuntime llmRuntime, VoiceServiceFactory.VoiceRuntime voiceRuntime) {
        this.paths = paths;
        this.config = config;
        this.userRepository = userRepository;
        this.meetingRepository = meetingRepository;
        this.authService = authService;
        this.roleService = roleService;
        this.meetingService = meetingService;
        this.voiceService = voiceRuntime.service();
        this.llmDisplayName = llmRuntime.displayName();
        this.llmStatusNote = llmRuntime.statusNote();
        this.llmOnlineConfigured = llmRuntime.onlineConfigured();
        this.voiceDisplayName = voiceRuntime.displayName();
        this.voiceStatusNote = voiceRuntime.statusNote();
        this.voiceCloudActive = voiceRuntime.cloudActive();
    }

    public AppPaths paths() {
        return paths;
    }

    public AppConfig config() {
        return config;
    }

    public UserRepository userRepository() {
        return userRepository;
    }

    public MeetingRepository meetingRepository() {
        return meetingRepository;
    }

    public AuthService authService() {
        return authService;
    }

    public RoleService roleService() {
        return roleService;
    }

    public MeetingService meetingService() {
        return meetingService;
    }

    public VoiceService voiceService() {
        return voiceService;
    }

    public String llmDisplayName() {
        return llmDisplayName;
    }

    public String llmStatusNote() {
        return llmStatusNote;
    }

    public boolean llmOnlineConfigured() {
        return llmOnlineConfigured;
    }

    public String voiceDisplayName() {
        return voiceDisplayName;
    }

    public String voiceStatusNote() {
        return voiceStatusNote;
    }

    public boolean voiceCloudActive() {
        return voiceCloudActive;
    }
}
