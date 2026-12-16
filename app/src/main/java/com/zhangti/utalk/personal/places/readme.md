# 收藏地点

Place.kt 保存名称、别名、高德坐标、地址、描述、置顶状态和时间。每个收藏只有一个点，具体用途写进描述。
PlaceRepository.kt 通过 PersonalDatabase.places 操作 places 表。删除地点后同步刷新联系人关联，不删除联系人。
