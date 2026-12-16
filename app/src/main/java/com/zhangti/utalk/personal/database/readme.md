# 个人数据库

PersonalDatabase.kt 管理地点、联系人、联系方式和地点关联。首次创建 personal.db 时只读打开 places.db，事务内逐字段比对，失败回滚，旧库保留且不会重复导入。后续升级使用 onUpgrade。

两仓库在 IO 线程共用写锁。个人数据库与旧库均排除在系统自动备份和设备迁移之外。
