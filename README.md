# SimMeeting · 软件开发团队模拟系统

**仓库地址**：https://github.com/wesgotcha/SimMeeting

Java 17 版“软件开发团队模拟系统”，围绕模拟项目 **校园二手交易平台 CampusTrade v1.0**，完整跑通：

> **登录 → 选择角色 → 会前自检（API Key 导入情况 / 导入方式 / 麦克风选择） → 选择会议 → 按预设出场顺序 AI 开场 / 用户发言 → 文字/语音多轮讨论 → 结束会议生成纪要 → 保存记录 → 重启查看历史**

- 7 个内置角色，登录后任选其一，其余 6 个角色由 LLM 扮演；AI 不串角、不替用户发言。
- 3 类会议模板（需求评审会 / 设计评审会 / 迭代复盘会），默认 8 轮；每个模板**预设 7 个角色的出场顺序**：用户占据自己的位置，排在其前的 AI 角色先依次做简短开场，再轮到你发言；后续主回应者按同一预设顺序轮换。
- 语音播报：开场白与正式回应都遵循“AI 语音播报”开关（默认随豆包在线语音启用）；所有 AI 语音按发言顺序排队串行播放，一条播完并留约 0.25 秒停顿后再播下一条，开头有约 0.12 秒保护静音避免吞首字；`VOICE` 气泡与该条语音真正开始播放时同步显示（LLM/TTS 可提前预取，但上一位没念完时下一位的文字不会先出现），播报结束前锁定输入并提示等待。即使离线 Mock 纯文字模式，AI 角色之间也会保留约 1.1 秒显示间隔，不会瞬间刷出所有发言。
- 选角色后进入独立的“会前自检”页：展示 DeepSeek / 豆包 API Key 是否已导入、来源与运行模式，说明 3 种导入方式，支持在界面中安全录入 Key（密码遮罩、不回显、不写日志、仅保存到本机 gitignored 的 `config.properties`）并热重载；可枚举麦克风、选择/保存输入设备并做 1.5 秒输入电平测试（不消耗语音识别额度）。
- 接入 DeepSeek（OpenAI 兼容 HTTP API）与豆包（火山引擎）流式语音；同时提供 **Mock 离线对话** 与 **文件语音离线演示**，没有任何密钥也能完整演示全流程。
- 前后端都在一个 Java 进程里：**Java 17 + Swing 桌面界面 + 可执行 jar**。不需要 Spring Boot、数据库、前端框架或单独服务器。

---

## 1. 老师 / 评审快速运行

### 1.1 环境要求

- **JDK 17 或更高版本**（仅此一项）。
- Windows 10/11、macOS 或 Linux 桌面环境（需要图形界面；语音播放还需要可用扬声器，语音输入还需要麦克风）。
- 不需要安装 Maven；`release/SimMeeting.jar` 已包含全部运行依赖（仅内嵌 Gson）。

### 1.2 启动方式

**Windows（推荐）**：直接双击 `run.bat`。

- `run.bat` 会自动在 `JAVA_HOME`、`C:\Program Files\Eclipse Adoptium`、`C:\Program Files\Java`、`%USERPROFILE%\.jdks`、IntelliJ IDEA 自带 JBR 等位置寻找 **Java 17+**，找到后启动 `release/SimMeeting.jar`。
- 也可以通过命令行启动：

```bash
java -Dfile.encoding=UTF-8 -Dsimmeeting.home="E:\ALPHA4\SimMeeting" -jar release/SimMeeting.jar
```

**macOS / Linux**：

```bash
chmod +x run.sh
./run.sh
```

**演示账号**：`demo` / `Java@2026`（首次运行自动生成并加盐哈希保存）。
也可以点击登录页“注册”创建新账号（用户名唯一；密码至少 8 位且同时包含字母和数字）。

> 首次运行会在项目根目录创建 `data/`，其中包含 `users.json`、`roles.json`、`meetings/`、`voice/`。请确保项目目录可写（不要放在只读目录或 `Program Files` 等受保护目录）。

### 1.3 重新构建（可选）

已安装 Maven 3.9+ 时：

- Windows：双击 `build.bat`，或执行 `mvn clean package`，然后把 `target/SimMeeting.jar` 复制为 `release/SimMeeting.jar`（`build.bat` 会自动完成）。
- 任意平台：`mvn clean package` 后执行 `cp target/SimMeeting.jar release/SimMeeting.jar`。
- 只跑测试：`mvn test`。

---

## 2. 演示流程（3 分钟版）

1. 双击 `run.bat`，使用 `demo / Java@2026` 登录（或点“一键填入”再点“登录”）。
2. 在角色选择页选择任意角色（例如 `R04 赵磊 · 后端开发`），点击“以此角色进入团队会议”。
3. 进入独立“会前自检”页：
   - 左侧查看 DeepSeek / 豆包 API Key 导入情况（已导入 / 未导入、来源、当前运行模式）与 3 种导入方式；需要时在密码遮罩输入框录入 Key 并点“保存 Key 并重新检测”，留空表示不修改且不回显已有 Key；
   - 右侧选择麦克风输入设备，点“测试输入（约 1.5 秒）”确认有电平；点“刷新设备”重新枚举；选择结果保存到 `config.properties` 的 `audio.inputDevice`；
   - 点击“进入新建会议”（未配置 Key 也可进入，自动使用 Mock 对话与离线文件语音）。进入主界面后，侧栏“会前自检”可随时再次打开。
4. 在“新建会议”页选择会议模板与目标轮数（默认 8 轮），并可在“开始会议”按钮下方设置“LLM 对话”开关（开启使用在线 DeepSeek，取消后本场强制使用 Mock 离线脚本、不发起 LLM 请求；未配置 Key 时自动禁用）和“AI 语音播报”开关（默认随在线语音启用，进入会议后仍可随时切换）；点击“开始会议”。系统会按模板的预设出场顺序自动让排在用户角色之前的 AI 角色依次做简短开场（第 0 轮、不占正式轮次）；开启“AI 语音播报”时开场白同样会合成并串行播报，全部播完后才提示“现在轮到你发言”并解锁输入；若你的角色排第一，则由你直接开场。
5. 在输入框输入发言并回车。用户每发言一次，系统安排 **1–2 个 AI 角色**回应：
   - 写了 `@王工` 则优先由王工回应；`@周敏 @孙悦` 会由两位依次回应，第二位必须提出不同意见；
   - 没写 `@` 则按模板预设出场顺序（从用户之后的位置开始）轮换主回应者，并安排其“冲突搭档”提出不同意见；
   - 任何情况下，AI 都不会扮演或代替用户当前角色发言。
6. 语音交互：
   - 点击“语音发言”开始录音，再点击“结束并发送”；识别文本会自动作为用户发言发出。录音使用会前自检中选择的麦克风（留空则系统默认）。
   - 勾选“AI 语音播报”（或使用语音发言时会自动勾选）后，AI 回复先完成 TTS 合成并进入播放队列；`VOICE` 气泡在对应语音真正开始播放时同步出现，上一位没播完时下一位不会提前显示文字。播放完一条、停顿约 0.25 秒后才播下一位，期间输入与“语音发言”保持禁用，全部播完再提示下一轮；取消勾选则纯文字显示（仍保留角色间显示间隔），可节省合成额度。播放失败时才会退回文字并给出原因提示。
   - 语音识别、合成、麦克风或扬声器任一步失败，都会给出“发生了什么 + 可以怎么做”的提示，并自动退回文字继续会议。
7. 输入 `/switch R03`（或 `/switch 3`、`/switch 王工`）可在会议中切换角色：弹出二次确认，确认后更新角色并在对话与纪要中留下角色切换记录。
8. 完成 8 轮后输入 `/end` 或点击“结束会议”（提前结束也可以，仍会走完纪要流程）：弹出会议纪要，展示参与角色、讨论要点、主要分歧、结论、待办事项（负责人 + 截止日期）。
9. 关闭程序后重新打开，进入“历史会议”，仍可查看已保存会议的完整对话、纪要与文件位置。

### 模板预设出场顺序

| 会议模板 | 预设出场顺序（用户角色占自己的位置；排在其前的 AI 角色先开场） |
|---|---|
| 需求评审会 | R01 张岚（产品）→ R07 何总（客户）→ R03 王工（架构）→ R04 赵磊（后端）→ R05 周敏（前端）→ R06 孙悦（测试）→ R02 陈诚（项目经理） |
| 设计评审会 | R03 王工（架构）→ R04 赵磊（后端）→ R05 周敏（前端）→ R06 孙悦（测试）→ R02 陈诚（项目经理）→ R01 张岚（产品）→ R07 何总（客户） |
| 迭代复盘会 | R02 陈诚（项目经理）→ R01 张岚（产品）→ R03 王工（架构）→ R04 赵磊（后端）→ R05 周敏（前端）→ R06 孙悦（测试）→ R07 何总（客户） |

例：在需求评审会选 R04，开场会依次由 R01、R07、R03 做简短开场（开启“AI 语音播报”时逐条语音播报），然后轮到用户 R04；在迭代复盘会选 R01，则由 R02 先开场，然后轮到 R01。

### 可用命令

| 输入 | 作用 |
|---|---|
| `@王工 请评估接口风险` | 指定 1–2 个角色优先回应；`@` 自己会被拦截并提示 |
| `/switch R03` / `/switch 3` / `/switch 王工` | 切换当前用户角色（需二次确认，并写入记录） |
| `/end` | 结束会议、生成纪要并保存 `.json` 与 `.txt` |
| `/help` | 查看命令帮助 |
| `Enter` / `Shift+Enter` | 发送 / 在输入框内换行 |

---

## 3. 接入真实 API（DeepSeek + 豆包语音）

所有密钥只从 **`config.properties`** 或 **环境变量** 读取，代码中不写死任何 Key。`config.properties` 已被 `.gitignore` 忽略，不会进入 git。

### 3.1 导入方式（三种，优先级：环境变量 > config.properties）

1. **会前自检页界面录入（推荐）**：选角色后进入会前自检页，在“DeepSeek API Key”“豆包语音 API Key”密码框中粘贴 Key，点击“保存 Key 并重新检测”。
   - 输入框使用 `JPasswordField` 遮罩，不能复制/剪切；保存后输入框立即清空，界面只显示“已导入 + 来源”，不回显 Key；程序日志与错误提示不记录 Key。
   - 只写入项目根目录的本机 `config.properties`（保留注释与其他配置，临时文件 + 原子替换，POSIX 下尽量设为仅所有者可读写）；保存后**热重载** DeepSeek / 豆包服务，无需重启。
   - 留空表示不修改已有 Key；已有的 Key 不会被读回显示。
2. **手动编辑 `config.properties`**：`copy config.example.properties config.properties`（或 `cp`），按 3.2 / 3.3 填写后重启程序，或在会前自检页点“重新检测”/“进入新建会议”触发热重载。
3. **环境变量**（优先级最高，重启或重新检测后生效）：
   - LLM：`DEEPSEEK_API_KEY`、`DEEPSEEK_BASE_URL`、`DEEPSEEK_MODEL`、`LLM_PROVIDER`
   - 语音：`DOUBAO_API_KEY`、`DOUBAO_APP_ID`、`DOUBAO_ACCESS_TOKEN`、`DOUBAO_ASR_MODE`、`DOUBAO_TTS_MODE`、`DOUBAO_RESOURCE_ID`、`VOICE_PROVIDER`

启动后，侧栏“运行模式”和会前自检页都会显示当前生效的 LLM / 语音模式及 Key 来源；把鼠标悬停在标签上可看到详细状态说明。

### 3.1.1 会前自检页与麦克风选择

- **左侧「API Key 导入情况」**：分别显示 DeepSeek 与豆包是否已导入、凭据来源（配置文件 / 环境变量 xxx）、当前模型/ASR/TTS 模式、当前运行状态（例如 Mock 离线、文件语音、实时 ASR 2.0 + TTS 2.0）。只显示状态，不显示任何 Key 内容。
- **左侧「导入方式与 Key 录入」**：展示 3 种导入方式、配置文件路径（已存在/尚未创建）、密码遮罩输入框、“保存 Key 并重新检测”“打开配置位置”按钮与安全提示。
- **右侧「麦克风输入设备」**：下拉框列出系统可用的输入设备（含“系统默认输入设备”）；点击“刷新设备”重新枚举；点击“测试输入（约 1.5 秒）”读取实际音量电平并给出峰值/平均值与建议（只读本地音频，不发起识别请求、不消耗豆包额度）。选择后点“保存 Key 并重新检测”或“进入新建会议”即写入 `config.properties` 的 `audio.inputDevice`（`MicrophoneCapture` 按设备名打开对应输入线）。若已保存的设备当前不存在会给出警告，可重新选择或恢复系统默认。
- **底部**：“重新检测”仅重新读取配置并刷新状态；“进入新建会议”会先保存当前改动再进入主界面。所有修改无需重启即可生效。

> 说明：界面录 Key 的安全性取决于本机环境——Key 仅落在已被 `.gitignore` 忽略的本地 `config.properties`，不会写入 `data/`、会议记录或日志，也不会在界面回显；但仍请不要截图、提交或分享该文件，公用电脑使用后请清理。

### 3.2 DeepSeek 对话配置

```properties
llm.provider=auto
deepseek.apiKey=sk-你的DeepSeekKey
deepseek.baseUrl=https://api.deepseek.com
deepseek.model=deepseek-flash
deepseek.timeoutSeconds=30
deepseek.maxTokens=800
deepseek.temperature=0.8
deepseek.disableThinking=true
llm.fallbackToMock=true
```

实现要点：

- 接口：`POST {deepseek.baseUrl}/chat/completions`，`Authorization: Bearer <apiKey>`，OpenAI 兼容格式。
- 默认模型为 **`deepseek-flash`**（按当前 DeepSeek 文档推荐）；如你的账号仍使用旧模型名，把 `deepseek.model` 改为 `deepseek-chat` 即可。
- `deepseek.disableThinking=true` 会发送 `thinking: {"type":"disabled"}`，降低角色扮演场景的延迟。
- 超时默认 30 秒；超时、网络错误、429、5xx、响应异常会**失败重试 1 次**；仍失败且 `llm.fallbackToMock=true` 时自动切换 Mock 并在聊天区提示，下一轮仍会重新尝试在线服务。
- 401/403（Key 无效）、429（限流/余额不足）、超时、断网等都有针对性的中文提示（说明原因 + 如何修复），不会泄露 Key。
- `llm.provider=auto`：填了 `deepseek.apiKey` 就用 DeepSeek，否则用 Mock；`http`：强制在线（缺 Key 自动回退 Mock 并提示）；`mock`：完全离线，不发任何网络请求。

### 3.3 豆包语音配置（同时兼容新版与旧版接口）

系统按以下协议实现，通过 `doubao.asr.mode` 与 `doubao.tts.mode` 切换；**识别与合成可以混搭**，只要对应凭据齐全：

| 环节 | 新版 API Key（当前默认） | 其他兼容模式 |
|---|---|---|
| 流式语音识别 ASR | `doubao.asr.mode=realtime`，需要 `doubao.apiKey`（控制台开通“流式语音识别 2.0”）。`wss://openspeech.bytedance.com/api/v3/speech-to-text/realtime`，纯 JSON 事件帧，`session.create`（模型 `seed-asr-realtime-2.0`）+ `input_audio_buffer.append`（16kHz/16bit/单声道 PCM，100ms 一包），`server_vad` 自动断句，流式返回 partial / completed 文本。 | `doubao.asr.mode=sauc`，需要 `doubao.appId` + `doubao.accessToken`（或新版 `doubao.apiKey`）。`wss://openspeech.bytedance.com/api/v3/sauc/bigmodel`，二进制协议（4 字节头 + 可选 sequence + 大端长度 + gzip JSON/PCM），首包 `full client request`，音频包 100ms，末包带最后一包标记并附 400ms 静音。 |
| 语音合成 TTS | `doubao.tts.mode=v2`（默认），需要 `doubao.apiKey`（控制台开通“语音合成 2.0”，音色为 `*_uranus_bigtts`）。`POST https://openspeech.bytedance.com/api/v3/tts/unidirectional`，请求头 `X-Api-Key` + `X-Api-Resource-Id: seed-tts-2.0` + `X-Api-Request-Id`，`req_params` 传 `text`、`speaker`、`audio_params.format=pcm/sample_rate=16000`；响应为逐行 JSON，取 `data` 字段 Base64 PCM 拼接，末行 `code=20000000` 结束。 | `doubao.tts.mode=v3`，需要 `doubao.apiKey` 且项目开通“语音合成 3.0”。`POST https://voice.cn-beijing.volces.com/api/v3/text-to-speech/{voice_id}/streaming`，JSONL 流式响应，逐行取 `event=audio` 的 Base64 PCM 并解码拼接，模型 `doubao-seed-tts-3.0`。<br>`doubao.tts.mode=v1`，需要 `doubao.appId` + `doubao.accessToken`。`POST https://openspeech.bytedance.com/api/v1/tts`，`Authorization: Bearer;<accessToken>`，`operation=query`，返回 `code=3000` 与 Base64 PCM（超长文本自动按句切分）。 |

**只开通了新版 API Key 的最小配置**（流式语音识别 2.0 + 语音合成 2.0，默认推荐）：

```properties
voice.provider=auto
doubao.apiKey=你的豆包语音APIKey
doubao.asr.mode=realtime
doubao.tts.mode=v2
# 其余保持默认即可
```

> 如果控制台显示“语音合成 3.0”已开通，可把 `doubao.tts.mode` 改为 `v3`；如果只开通了“语音合成 2.0”，请保持 `v2`。如果调用返回 `requested resource not granted`，说明当前 API Key 所属项目尚未开通对应模型（开通管理按项目隔离），或需要切换到已开通的模式。

**只开通了旧版应用（AppID + Access Token）的配置**（SAUC + TTS V1）：

```properties
voice.provider=auto
doubao.appId=你的AppID
doubao.accessToken=你的AccessToken
doubao.asr.mode=sauc
doubao.tts.mode=v1
doubao.asr.resourceId=volc.bigasr.sauc.duration
# 旧版 TTS 的音色 voice_type 请按已开通音色覆盖：
doubao.voice.R01=zh_female_cancan_mars_bigtts
doubao.voice.R02=zh_male_M392_conversation_wvae_bigtts
doubao.voice.R03=zh_male_ahu_conversation_wvae_bigtts
doubao.voice.R04=zh_male_yangguangqingnian_mars_bigtts
doubao.voice.R05=zh_female_wanwanxiaohe_moon_bigtts
doubao.voice.R06=zh_female_qingxin_mars_bigtts
doubao.voice.R07=zh_female_wenrouxiaoya_moon_bigtts
```

> 说明：旧版 TTS V1 的音色可用性取决于账号已开通的 `voice_type`。如果提示 `3050 音色不存在` 或授权不足，请以火山引擎控制台“音色列表”为准，修改 `doubao.voice.R01`–`R07`。新版 TTS 2.0 的默认映射使用 7 个 2.0 通用音色（`*_uranus_bigtts`）；TTS 3.0 使用 7 个 3.0 音色（`multi_*_v3_uranus_bigtts`），两套音色 ID 不通用，覆盖 `doubao.voice.*` 时请与当前 `doubao.tts.mode` 匹配。

**7 个角色默认音色映射（TTS 2.0，默认）**

| 角色 | 默认 `speaker`（2.0，`*_uranus_bigtts`） | TTS 3.0 音色（`tts.mode=v3` 时） |
|---|---|---|
| R01 张岚 · 产品负责人 | `zh_female_cancan_uranus_bigtts` | `multi_female_zhixingnv_v3_uranus_bigtts` |
| R02 陈诚 · 项目经理 | `zh_male_ruyayichen_uranus_bigtts` | `multi_male_m191_v3_uranus_bigtts` |
| R03 王工 · 架构师 | `zh_male_m191_uranus_bigtts` | `multi_male_taocheng_v3_uranus_bigtts` |
| R04 赵磊 · 后端开发 | `zh_male_liufei_uranus_bigtts` | `multi_male_yangguangqingnian_v3_uranus_bigtts` |
| R05 周敏 · 前端开发 | `zh_female_xiaohe_uranus_bigtts` | `multi_female_tuanzi_v3_uranus_bigtts` |
| R06 孙悦 · 测试工程师 | `zh_female_vv_uranus_bigtts` | `multi_female_wenroushunv_v3_uranus_bigtts` |
| R07 何总 · 客户代表 | `zh_male_dayi_uranus_bigtts` | `multi_female_wenrouxiaoya_v3_uranus_bigtts` |

其他语音配置项：

```properties
# auto：豆包凭据齐全就用豆包，否则用文件语音；doubao：强制豆包；file：强制离线文件语音
voice.provider=auto
# 以下地址留空即使用默认值，一般不需要修改
doubao.asr.url=
doubao.asr.saucUrl=
doubao.asr.realtimeModel=seed-asr-realtime-2.0
doubao.asr.auth=auto          # sauc 鉴权：auto / apiKey / appKey
# TTS 2.0（默认）
doubao.tts.mode=v2
doubao.tts.v2Url=
doubao.tts.v2ResourceId=seed-tts-2.0
# TTS 3.0（可选）
doubao.tts.modelId=doubao-seed-tts-3.0
doubao.tts.v3BaseUrl=https://voice.cn-beijing.volces.com
# TTS V1（旧版）
doubao.tts.v1Url=https://openspeech.bytedance.com/api/v1/tts
doubao.tts.cluster=volcano_tts
```

**离线“文件语音”演示**（`voice.provider=file`，或未配置完整豆包凭据时的自动回退）：

- 语音发言：读取 `data/voice/mock_transcript.txt`（忽略 `#` 开头的注释行，多行拼接成一句）作为“识别文本”，自动发送，并标记为 `VOICE`。
- AI 语音回复：生成提示音 WAV 写入 `data/voice/out/offline_tts_<角色>_<时间>.wav` 并尝试播放，消息标记为 `VOICE`；若没有可用音频输出设备，会保留文字并提示。
- 实际效果：离线也能完整演示“语音发言 → AI 语音回复（提示音）→ 记录 VOICE”闭环。可随时编辑 `mock_transcript.txt` 模拟不同的语音内容。

**语音失败回退规则**

- 麦克风不可用 / 未授权 / 被占用、豆包识别连接失败或返回错误、识别结果为空 → 在聊天区显示明确提示（例如“无法访问麦克风…请检查系统权限；也可以直接用文字发言”），输入框与文字发送保持可用。
- 语音合成鉴权失败、音色未开通、额度不足、网络失败、没有音频输出设备 → 保留 AI 文字回复（消息方式记为 `TEXT`）并提示；会议继续。
- 语音与文字可在同一场会议中任意混合。

### 3.4 安全约定

- API Key 仅从 `config.properties` 或环境变量读取；**不要提交 `config.properties`**，不要截图或发到群里。
- 会前自检页录入 Key 使用密码遮罩输入框，保存后立即清空、不回显已有 Key；`ConfigFileEditor` 原子更新配置文件且错误信息不回显配置值；运行日志/错误提示不记录明文 Key、密码或完整个人信息，只记录错误类型与可操作建议。
- 密码使用 **PBKDF2-HMAC-SHA256 + 16 字节随机盐（120,000 次迭代）** 存储；`data/users.json` 仅保存 `passwordHash` 与 `salt`。
- 登录失败统一提示“用户名或密码错误”，不泄露用户名是否存在。

---

## 4. 数据与文件

| 路径 | 内容 |
|---|---|
| `config.properties` | 本地配置、密钥与麦克风选择（**不提交**，参考 `config.example.properties`；`audio.inputDevice` 留空为系统默认输入设备） |
| `data/users.json` | 用户列表（id、用户名、加盐哈希、盐、创建时间） |
| `data/roles.json` | 7 个内置角色的快照（启动时写入） |
| `data/meetings/drafts/draft_<meetingId>.json` | 进行中会议的草稿（每次发言后更新） |
| `data/meetings/meeting_yyyyMMdd_HHmmss.json` | 正式会议记录（类型、议题、用户、角色切换、全部消息、纪要） |
| `data/meetings/meeting_yyyyMMdd_HHmmss.txt` | 同上的人类可读 UTF-8 文本版（每场结束会议同时生成） |
| `data/voice/mock_transcript.txt` | 离线文件语音的模拟识别文本 |
| `data/voice/out/*.wav` | 离线文件语音生成的提示音 WAV |

每条非系统消息记录：**时间、发言人、角色编号/岗位、方式（`TEXT` / `VOICE`）、内容、是否 AI、轮次**。
`meeting_*.json` 示例结构（节选）：

```json
{
  "id": "…",
  "username": "demo",
  "template": "REQUIREMENTS_REVIEW",
  "topic": "锁定 CampusTrade v1.0 的范围与验收标准",
  "initialUserRoleId": "R04",
  "userRoleId": "R03",
  "roleSwitchNotes": ["赵磊（后端开发） → 王工（架构师）"],
  "status": "FINISHED",
  "targetRounds": 8,
  "currentRound": 8,
  "messages": [
    {"timestamp": "2026-12-22 15:29:15", "speakerRoleId": "R01", "speakerName": "张岚",
     "speakerTitle": "产品负责人", "type": "VOICE", "ai": true, "round": 1, "content": "…"}
  ],
  "summary": {
    "participants": ["…"],
    "keyPoints": ["…"],
    "disagreements": ["…"],
    "conclusions": ["…"],
    "todos": [{"task": "…", "ownerRoleId": "R02", "ownerName": "陈诚（项目经理）", "due": "12月25日（3 天内）"}]
  }
}
```

文件读写全部显式使用 UTF-8、try-with-resources，JSON 使用“写临时文件 + 原子替换”，写失败会转换为 `StorageException`，提示检查目录写权限。

---

## 5. 项目结构

```text
SimMeeting/
├─ README.md                       # 项目说明、运行方式与配置指南
├─ pom.xml                         # Maven 配置：JDK 17、Gson、JUnit 5、Shade 可执行 jar
├─ config.example.properties       # 配置示例（提交到 git）
├─ run.bat / run.sh / build.bat    # 一键启动 / 构建脚本
├─ .gitignore / .gitattributes     # 忽略本地配置、数据、构建输出与文档目录；统一换行
├─ release/
│  ├─ SimMeeting.jar               # 已打包的可执行 jar（内嵌 Gson）
│  └─ SimMeeting-1.0.0.zip         # 发布压缩包（含启动脚本、jar、配置示例与 README）
└─ src/
   ├─ main/java/com/simmeeting/
   │  ├─ App.java                  # 入口：加载配置、装配服务、启动 Swing
   │  ├─ config/                   # AppPaths、AppConfig、ConfigFileEditor（读取配置与安全更新本机配置）
   │  ├─ model/                    # User、Role、Meeting、Message、MessageType、MeetingStatus、MeetingTemplate、MeetingSummary、TodoItem、LlmRequest、LlmReply
   │  ├─ exception/                # TeamSimException 及 Auth/Validation/Llm/Voice/Storage 子类
   │  ├─ repository/               # UserRepository / MeetingRepository 接口 + JsonUserRepository / JsonMeetingRepository 实现
   │  ├─ service/                  # AppBootstrap、AppServices、AuthService、PasswordHasher、RoleCatalog、RoleService、MeetingService、SpeakingOrder、ResponderSelector、SummaryService、TurnListener、ProjectInfo
   │  ├─ llm/                      # LlmClient 接口、HttpLlmClient、MockLlmClient、FallbackLlmClient、LlmClientFactory、PromptBuilder、OutputGuard
   │  ├─ voice/                    # VoiceService/VoiceInputSession 接口、DoubaoVoiceService（Realtime/SAUC ASR + TTS 2.0/3.0/V1）、DoubaoRealtimeAsrSession、DoubaoSaucAsrSession、FileVoiceService、AudioPlayer、MicrophoneCapture、AudioDevices、SaucProtocol、PcmAudio、VoiceServiceFactory
   │  ├─ ui/                       # Swing 界面：MainFrame、LoginPanel、RoleSelectPanel、PreflightPanel（会前自检）、AppShellPanel、MeetingSetupPanel、MeetingPanel、HistoryPanel、SummaryDialog、MeetingDetailView、Theme、UiComponents、HtmlUtil
   │  └─ util/                     # Ids、JsonUtil、TimeUtil
   └─ test/java/com/simmeeting/    # JUnit 5 测试（60 个）：config/、llm/、repository/、service/、voice/
```

### 5.1 面向对象与技术点对应

| spec 要求 | 实现 |
|---|---|
| 类与对象、封装、集合 | `User` / `Role` / `Meeting` / `Message` 等字段私有；`List<Role>` 保持顺序、`Map<String,Role>` 按编号查找、`List<Message>` 保存对话；角色卡对外返回只读集合 |
| 继承与接口 | `TeamSimException` 及 5 个子类；`LlmClient` 接口 + `HttpLlmClient` / `MockLlmClient` / `FallbackLlmClient`；`VoiceService` 接口 + `DoubaoVoiceService`（云）/ `FileVoiceService`（文件） |
| 网络编程 | `java.net.http.HttpClient` 调 DeepSeek、豆包 TTS、豆包 WebSocket；超时、状态码分类、JSON 解析、错误映射 |
| 多线程 | `SwingWorker` 执行 LLM 请求、语音连接/识别、结束保存，Swing EDT 不阻塞；`MicrophoneCapture` 独立采集线程；`AudioPlayer` 单线程播放；`HttpClient` 的 WebSocket 回调 |
| 文件 IO | UTF-8 读写、try-with-resources、追加/原子写、草稿与正式记录分别存储 |
| 异常处理 | 空输入、非法命令、密码/用户名错误、角色编号无效、LLM 超时/401/429/网络/5xx、音频设备不可用、语音输入/输出失败、文件无权限均转换为可操作的中文提示，程序不崩溃不卡死 |
| 设计模式 | **Strategy**：`LlmClient`、`VoiceService`；**Factory**：`LlmClientFactory`、`VoiceServiceFactory`；**Repository**：`UserRepository`、`MeetingRepository` + JSON 实现 |
| 配置与安全 | `AppConfig` 读取配置文件/环境变量；`config.example.properties` 提交、`config.properties` 忽略；密码 PBKDF2 加盐哈希 |

### 5.2 角色规则如何落地

- **知识边界**：提示词要求“只基于本岗位知识发言，不知道就提问”；角色卡包含目标、关注点、风格、盲区、典型表达。
- **不替用户发言**：`ResponderSelector` 永远排除用户当前角色（即使被 `@` 自己也会拦截并提示）；系统/用户提示词都明确禁止扮演用户角色。
- **立场稳定**：提示词要求不因施压放弃职责；Mock 脚本中每个角色的“分歧版本”都是岗位视角的反对意见。
- **必须有分歧**：未点名时主回应者的“冲突搭档”被要求提出不同意见；点两名角色时第二位也被要求提出不同意见；若在线模型首次回复没有明确不同意见，会带强化指令重试一次；Mock 分歧语句必定包含“不同意/有不同意见/提个反例”等明确标记；纪要“主要分歧”至少列出两个不同角色。
- **不串角、不泄露**：提示词严禁复述系统提示词/内部规则/API Key；`OutputGuard` 清理角色名前缀、代码块，发现响应包含内部规则标记或提示词结构时判为安全拦截并重试/降级；Mock 不读取系统提示词。
- **可切换**：`/switch` 在界面弹出二次确认，确认后更新用户角色、追加系统消息并写入 `roleSwitchNotes`，纪要中记录切换前后角色。

### 5.3 可选配置项（一般无需修改）

- `deepseek.maxTokens`（默认 800）、`deepseek.temperature`（默认 0.8）、`deepseek.disableThinking` 类配置见 `config.example.properties`。
- `llm.fallbackToMock=false` 可关闭自动降级；此时若在线调用仍失败，`MeetingService` 仍会用内置 Mock 兜底完成当前发言并在聊天区提示，确保会议不中断。
- `deepseek.timeoutSeconds` 支持 5–120 秒（默认 30）；设置为非法值时自动回退默认值。

---

## 6. 测试

```bash
mvn test
```

当前共 **60 个 JUnit 5 测试**，全部通过，覆盖：

- `AuthServiceTest`：演示账号、PBKDF2 加盐哈希、密码规则、用户名唯一（忽略大小写）、错误提示、重启后登录。
- `RoleCatalogTest`：7 个角色完整字段、唯一编号/姓名、7 个不同 TTS 2.0/3.0/V1 音色、编号/数字/姓名/岗位解析、只读集合。
- `PromptAndMockLlmTest`：提示词包含角色设定、项目背景、会议议题、最近 6 条对话、用户当前角色、“只输出该角色的一段发言”；7 个角色 Mock 回复互不相同且长度合理；分歧语句必含明确不同意见；`OutputGuard` 防泄露。
- `HttpLlmClientTest`：本地 `HttpServer` 模拟 DeepSeek 接口——成功请求结构、401 不重试、429 重试一次后成功、5xx 重试一次后失败、超时、非法 JSON/提示词泄露拦截、降级封装、Factory 模式选择。
- `MeetingServiceTest`：三类模板预设出场顺序覆盖 7 个角色且不重复；用户之前的 AI 角色按预设顺序做第 0 轮开场、用户排第一时直接开场、开场完成前禁止发言、开场幂等；开场/首轮 `chooseAiDeliveryType` 必须在消息创建前执行（返回 `VOICE` 时消息为 `VOICE`，不会提前生成文字消息；抛异常时回退 `TEXT` 并产生提示）；离线完整 8 轮会议与保存文件、@ 优先、禁止 @ 自己、从用户之后按预设顺序轮换与冲突搭档、角色切换记录、提前结束仍走完纪要、三类模板结论不同、LLM 失败兜底不崩溃（含开场阶段）、空输入/超长输入/第 9 轮拦截、语音输入记录为 `VOICE`、AI 语音回复记为 `VOICE` 及语音播报异常时回退 `TEXT`。
- `PreflightConfigTest`：`ConfigFileEditor` 只更新目标键并保留注释与其他配置、缺失时从示例创建、清理值中的换行、错误信息不回显密钥；`AppConfig` 的 `audio.inputDevice` 与 Key 来源（配置文件 / 空来源）读取。
- `RepositoryTest`：会议 JSON/TXT 往返、文件名规则、重复秒后缀、草稿清理、损坏会议文件跳过、只读/路径错误转换为 `StorageException`、用户仓储读写与大小写不敏感唯一性。
- `VoiceAndConfigTest`：文件语音读取模拟文本、WAV 生成、PCM/WAV 头校验、SAUC 二进制协议帧构造与解析（首包/音频/正负序列/服务端响应/错误帧）、配置默认值/覆盖/非法值回退、VoiceServiceFactory 在 2.0/3.0/旧版/缺凭据/强制文件模式下的选择。
- `AudioPlayerTest`：用伪输出线验证 FIFO 串行播放（第二段不会在第一段排空前开始/打断）、开始播放回调只在对应音频真正开始时触发一次且被取消的排队条目不触发、每段含开头保护静音 + PCM + 段尾停顿静音、`stopPlayback` 关闭当前线且跳过排队条目、无设备/设备被占用时抛 `VoiceException`。
- `DoubaoTtsV2Test`：本地 `HttpServer` 模拟 TTS 2.0 接口——校验 `X-Api-Key`/`X-Api-Resource-Id: seed-tts-2.0`/`speaker`/PCM 参数、多段 Base64 音频拼接、流内错误码提示、HTTP 403 错误信息提取。

> 真实外部 API 联调记录（2026-12-22）：DeepSeek `deepseek-flash` 单轮与完整 8 轮会议通过；豆包流式语音识别 2.0（`seed-asr-realtime-2.0`）使用中文语音样本（Windows SAPI 生成 WAV 后转为 16k PCM）验证 partial/completed 通过；豆包语音合成 2.0（`seed-tts-2.0`）7 个默认音色均成功返回 PCM，且 `AudioPlayer` 播放路径成功。真实 API 调用仍不放入自动化测试，避免消耗账户额度。

---

## 7. 常见问题排查

| 现象 | 原因与处理 |
|---|---|
| 双击 `run.bat` 提示找不到 Java 17 | 安装 JDK 17（如 Eclipse Temurin 17），或设置 `JAVA_HOME` 后重新打开 `run.bat`；脚本会自动搜索常见安装路径。 |
| 程序启动报权限/目录错误 | 项目目录不可写。把项目移动到用户目录（如 `D:\SimMeeting`）后重试；不要放在 `Program Files`。 |
| 侧栏显示 Mock 离线 | 没填 `deepseek.apiKey`。到“会前自检”页录入并保存，或填写 `config.properties` / 设置环境变量 `DEEPSEEK_API_KEY` 后点击“重新检测”。 |
| 会前自检显示“未导入”但已设置环境变量 | 环境变量优先级高于配置文件；确认启动程序的进程能看到该变量（从终端启动或重新打开程序后点“重新检测”）。 |
| DeepSeek 返回 401 | API Key 错误/过期或模型无权限；检查 `deepseek.apiKey`、`deepseek.model`。 |
| DeepSeek 返回 429 / 超时 | 限流、余额不足或网络不通；稍后重试或检查余额。开启 `fallbackToMock=true` 时会议不会中断。 |
| 找不到 config.properties | 文件必须放在项目根目录（与 `run.bat` 同级，或 `simmeeting.home` 指定目录）；可以在会前自检页点“保存 Key 并重新检测”自动从示例创建，也可以使用环境变量。 |
| 麦克风列表为空/测试失败 | 确认已插入麦克风、Windows 隐私设置允许桌面应用访问麦克风、设备未被其他程序独占；在会前自检页点“刷新设备”，优先选“系统默认输入设备”或具体设备后重新“测试输入”。 |
| 语音发言失败 | 未配置完整豆包凭据时会使用文件语音（读取 `data/voice/mock_transcript.txt`）；使用豆包时检查 `doubao.apiKey` 或 `appId/accessToken`、`asr.mode`、会前自检里选择的 `audio.inputDevice`、麦克风权限与是否被其他程序占用。 |
| 语音播报失败/没有声音 | 检查音频输出设备；豆包 TTS 失败时常见原因是当前项目未开通所选 TTS 模式、音色与 `tts.mode` 不匹配（2.0 用 `*_uranus_bigtts`，3.0 用 `multi_*_v3_uranus_bigtts`）或额度不足。失败会自动保留文字回复。 |
| 豆包提示 `requested resource not granted` 或 `resource ID is mismatched` | `not granted`：到豆包语音控制台左上角切换到 API Key 所属项目，在“开通管理”中开通对应模型（“语音合成 2.0”对应 `doubao.tts.mode=v2`，“语音合成 3.0”对应 `v3`），并确认 `doubao.tts.v2ResourceId=seed-tts-2.0`；`mismatched`：音色 ID 与当前 TTS 版本不匹配，用控制台已开通音色覆盖 `doubao.voice.R01`–`R07`。 |
| 豆包提示 `voice_type`/音色不存在 | 用控制台已开通音色覆盖 `doubao.voice.R01`–`R07`；V1、TTS 2.0 与 TTS 3.0 的音色 ID 不通用。 |
| 旧版 SAUC 鉴权失败 | 确认 `doubao.asr.mode=sauc`、`doubao.appId` + `doubao.accessToken` 或 `doubao.apiKey`、`doubao.asr.auth=auto`、`doubao.asr.resourceId`（旧模型 1.0 用 `volc.bigasr.sauc.duration`/`concurrent`，新模型 2.0 用 `volc.seedasr.sauc.*`）。 |
| 历史会议里的旧草稿 | 结束会议后草稿会自动清理；中途离开/退出的会议只保留在 `data/meetings/drafts/`，不会出现在历史列表。 |
| 修改记录格式/清空数据 | 关闭程序后删除 `data/` 再启动即可；演示账号会重新生成。**注意这会删除全部本地用户与会议记录。** |

---

## 8. 已知边界

- CampusTrade v1.0 仅是会议背景，本系统不实现商品发布/交易功能（按 spec 要求）。
- 语音为中文场景优化；豆包输出 PCM 16kHz 单声道，播放通过 Java Sound 完成，不依赖系统 ffmpeg。
- 在线 LLM 的发言由模型生成，系统通过提示词、角色轮换、分歧重试与输出拦截降低串角/泄露风险；离线 Mock 为确定性脚本，保证可重复演示。
- 本系统不收集遥测、不向除 DeepSeek / 火山引擎语音接口之外的第三方发送数据；所有会议记录只保存在本地 `data/`。
