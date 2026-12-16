# 联系人

前台常驻四个工具。定时任务只能查询。所有修改只作用于 UTalk 本地资料，不写手机通讯录，不发送消息。

| 工具 | 用法 |
|---|---|
| contact_search | query 匹配姓名、别名、描述、关系标签、电话或邮箱，也可传 id 或 is_self。每页 10 人，page 从 1 开始 |
| contact_save | 必填 name，可选 aliases、description、is_self、pinned、methods、links。本人只能创建一次，默认置顶 |
| contact_update | 用 id 指定联系人。仅传变更字段，aliases 和 description 整体替换，methods 和 links 逐项合并 |
| contact_delete | 用 id 删除联系人及其联系方式和关联，保留收藏地点 |

联系方式新增传 type 和 value，类型可用 phone、email、wechat 或自定义文字。可选 label、description、default。修改传联系方式自己的 id，删除该项再传 remove=true。
关联传 place_id 和 label，可选 description。解除同一项传 remove=true。坐标可由 place_search 按 id 查得。

置顶快照含姓名、别名、描述和地点关系。具体联系方式需按唯一人选传 include_methods=true 查询。描述中自行填写的隐私内容也会随置顶发送。历史工具调用和 Debug 记录保留当时数据。
