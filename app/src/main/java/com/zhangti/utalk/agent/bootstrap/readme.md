# Agent 启动装配

负责把配置、远程 MCP 服务、工具目录和会话上下文组装成可运行的出行 Agent 环境。

## 文件

- `TravelToolEnvironment.kt`：并行连接高德、自建 12306、飞友、DIDA、滴滴和彩云 MCP，过滤不可见工具，同时注册本地手机定位和时间工具，并给工具添加领域、风险、命名空间和核心/可搜索标记。12306 工具使用 `rail__` 命名空间且仅可搜索，每个定义都会附加“只查询、不能购票或下单”的能力边界。它管理 MCP Provider 的生命周期并返回加载报告。

滴滴连接由 DidiApp 跨会话持有。装配时包装滴滴工具。

四个 Attention 工具常驻，独立使用本机时间触发器，滴滴工具未加载时仍能创建定时提醒。

定时执行时仅加载标为只读的 MCP 工具，不注册拍照和 Attention 工具，避免后台操作订单或循环创建任务。

前台创建 AppWorkspace，注册常驻 app_display、map_show。后台定时任务不创建容器。

TravelToolEnvironment.kt 为地图和地点工具提供同一份收藏仓库，定时会话仅注册地点查询。

TravelToolEnvironment.kt 从 PersonalDatabase 获取共享仓库。前台注册四个常驻联系人工具，后台仅查询。

TravelToolEnvironment.kt 为每个前台会话创建独立的 EmailTools，定时任务不注册。
