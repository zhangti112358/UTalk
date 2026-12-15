# 滴滴订单

- DidiApp.kt 管理当前账号的一笔订单，复用 MCP 连接。下单或查询成功启动跟踪，完单、取消时清理。订单和提醒按端点隔离，重开先查最新状态。
- Ride.kt 解析 structuredContent 和沙盒中文文本。接驾 ETA 仅在司机接单阶段有效，行程中的时间属于目的地。
- ui 订阅状态。主页面收起卡片后仍查订单，位置只在展开时刷新。

调试时选沙盒，依次测试叫车、收起卡片、“司机到之前三分钟提醒我”。沙盒可能从 8 分钟跳到已到达。刷新错误查 logcat 的 UTalkRide。

RideResult 兼容创建订单的 from/to 与查询的 trip.pickup/dropoff。DidiApp.refreshOrder 唤醒同一轮询协程，司机位置单独刷新。

展示层级由 AppWorkspace 决定。关闭只是隐藏卡片，订单轮询和已订阅的提醒继续。
