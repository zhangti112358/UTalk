# 收藏地点工具

前台默认加载四个工具，定时任务只能查询。所有坐标都用高德经度,纬度。每个收藏对应一个坐标，别名和描述由用户维护。

| 工具 | 参数 | 结果 |
| --- | --- | --- |
| place_search | id 或 query 可选，匹配名称、别名、地址和描述。page 默认 1 | 本地收藏，置顶优先，每页 10 项 |
| place_save | 必填 name 和 location，可选 aliases、address、description、pinned | 新收藏及其 ID，默认不置顶 |
| place_update | id 和至少一个变更字段 | 更新后地点。别名数组和描述整项替换，空数组或空字符串清空，省略则保留 |
| place_delete | id | 删除指定收藏，返回名称 |

示例输入

```json
{"name":"示例地点","location":"116.3975,39.9087","aliases":["示例"],"description":"从东门进","pinned":true}
```

置顶地点随每次模型请求发送，取消置顶或删除后停止附加。之前的对话、工具结果和 Debug 请求仍会保留当时的数据。
