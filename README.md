# UTalk

让计算机听懂人话！

## 能做什么

UTalk 是一个语音软件，已支持的功能有：

- 查路线、天气、火车余票、航班和酒店。
- 搜索网页、阅读网页正文，也可以让助手拍一张照片并结合原图回答追问。
- 在本机保存对话历史。设置里的 Agent Debug 可以查看模型请求、工具参数和返回结果。

## 快速开始

1. 用 Android Studio 打开项目，将根目录的 `secrets.properties.example` 复制为 `secrets.properties`。
2. 填写 `deepseek` 即可文字对话；语音识别和播报还需填写 `doubao`。其他服务密钥按需填写，也可在 App 设置中配置。
3. 连接 Android 手机，在 Android Studio 中运行 `app`，或执行 `./gradlew :app:installDebug` 安装。

## 开发文档

[Agent 架构](app/src/main/java/com/zhangti/utalk/agent/readme.md) · [出行工具接口](doc/mcp-tools/readme.md) · [上下文管理](doc/context-token-budget.md)
