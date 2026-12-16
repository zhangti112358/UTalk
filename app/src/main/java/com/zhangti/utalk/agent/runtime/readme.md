# Agent 运行时

负责驱动一次完整的“模型推理 → 工具调用 → 继续推理”循环，并向 UI 输出结构化运行事件。

## 文件

- `AgentLoop.kt`：Agent 的核心循环，持续消费模型流、执行工具并把工具结果写回上下文，直到得到最终回答或达到调用上限。
- `AgentConversation.kt`：定义文字 UI 和语音会话共同依赖的发送、取消与播报打断记录接口。
- `AgentModelCaller.kt`：每次模型 API 调用的统一入口，确保请求快照与实际输入一致；从流中单次捕获实际用量，校准估算并调用独立记录回调，统计失败不影响输出。
- `AgentEvents.kt`：定义流式文本、工具开始/结束、完成、失败和取消等运行事件。
- `AgentCancellation.kt`：保存当前模型流并传播取消信号，使 UI 可以立即中断生成。
- `ToolCallAccumulator.kt`：按照工具调用的稳定索引合并流式返回的名称、ID 和参数分片。
- `TextAgentSession.kt`：文字与语音共用的 Agent 会话门面，每次创建全新内存上下文和持久化历史记录器，并允许语音层写入播报打断事实。
- `CommonInfoPrompt.kt`：把设置页保存的少量常用信息作为参考资料附加到新会话的系统提示词。

- AgentScheduler.kt 在会话空闲时交付提醒，语音模式委托 tryReminder 判断是否可以开口。默认提醒策略见 TextAgentSession 的系统提示词。

TextAgentSession.recordReminder 在会话空闲时将到期文字作为提醒事件和已交付回复记录。关闭连接池在后台线程执行。

ScheduledTaskRunner.kt 在独立会话复用主 Agent 循环，和前台轮次共用公平锁。任务指令需包含必要参数，执行时不自动恢复原对话。

TextAgentSession 在前台注入 UI_PROMPT，每次请求读取 AppWorkspace.summary。界面状态不作为新消息累积。

TextAgentSession.kt 每次请求从地点仓库取置顶快照。明确匹配的收藏坐标直接用于地图和出行。

TextAgentSession.kt 注入置顶联系人快照，提示模型按唯一 ID 编辑、区分删除联系人和移除单项。

TextAgentSession.kt 注入最新草稿状态及语音核对、自然语言确认和只读查信规则，联系人地址按需查询。
