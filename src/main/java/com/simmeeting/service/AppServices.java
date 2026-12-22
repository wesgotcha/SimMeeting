package com.simmeeting.service;

import com.simmeeting.config.AppConfig;
import com.simmeeting.config.AppPaths;
import com.simmeeting.exception.StorageException;
import com.simmeeting.exception.TeamSimException;
import com.simmeeting.llm.LlmClientFactory;
import com.simmeeting.llm.MockLlmClient;
import com.simmeeting.repository.MeetingRepository;
import com.simmeeting.repository.UserRepository;
import com.simmeeting.voice.VoiceService;
import com.simmeeting.voice.VoiceServiceFactory;

/**
 * 应用级服务容器，由 AppBootstrap 一次性装配完成，界面只依赖该容器。
 * 会前自检保存配置后可调用 reloadFromConfig() 热重载 LLM 与语音服务。
 */
public class AppServices {
    private final AppPaths paths;
    private final UserRepository userRepository;
    private final MeetingRepository meetingRepository;
    private final AuthService authService;
    private final RoleService roleService;
    private volatile AppConfig config;
    private volatile MeetingService meetingService;
    private final MeetingService mockMeetingService;
    private volatile VoiceService voiceService;
    private volatile String llmDisplayName;
    private volatile String llmStatusNote;
    private volatile boolean llmOnlineConfigured;
    private volatile String voiceDisplayName;
    private volatile String voiceStatusNote;
    private volatile boolean voiceCloudActive;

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
        this.mockMeetingService = new MeetingService(new MockLlmClient(), roleService, meetingRepository);
        this.voiceService = voiceRuntime.service();
        this.llmDisplayName = llmRuntime.displayName();
        this.llmStatusNote = llmRuntime.statusNote();
        this.llmOnlineConfigured = llmRuntime.onlineConfigured();
        this.voiceDisplayName = voiceRuntime.displayName();
        this.voiceStatusNote = voiceRuntime.statusNote();
        this.voiceCloudActive = voiceRuntime.cloudActive();
    }

    /**
     * 重新读取 config.properties 并重建 LLM/语音服务，用于会前自检保存 Key 或更换麦克风后立即生效。
     */
    public synchronized void reloadFromConfig() throws TeamSimException {
        AppConfig newConfig;
        try {
            newConfig = AppConfig.load(paths.configFile());
        } catch (IllegalStateException e) {
            throw new StorageException(e.getMessage() == null ? "读取配置失败。" : e.getMessage(), e);
        }
        LlmClientFactory.LlmRuntime llmRuntime = LlmClientFactory.create(newConfig);
        VoiceServiceFactory.VoiceRuntime voiceRuntime = VoiceServiceFactory.create(newConfig, paths);
        MeetingService newMeetingService = new MeetingService(llmRuntime.client(), roleService, meetingRepository);
        VoiceService oldVoice = this.voiceService;
        this.config = newConfig;
        this.meetingService = newMeetingService;
        this.voiceService = voiceRuntime.service();
        this.llmDisplayName = llmRuntime.displayName();
        this.llmStatusNote = llmRuntime.statusNote();
        this.llmOnlineConfigured = llmRuntime.onlineConfigured();
        this.voiceDisplayName = voiceRuntime.displayName();
        this.voiceStatusNote = voiceRuntime.statusNote();
        this.voiceCloudActive = voiceRuntime.cloudActive();
        if (oldVoice != null && oldVoice != this.voiceService) {
            try {
                oldVoice.close();
            } catch (RuntimeException ignored) {
                // 旧语音服务清理失败不影响新配置生效
            }
        }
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

    /**
     * useOnlineLlm=false 时强制使用 Mock 离线会议服务，不发起任何 LLM 网络请求。
     */
    public MeetingService meetingService(boolean useOnlineLlm) {
        return useOnlineLlm ? meetingService : mockMeetingService;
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
