package com.zhangti.utalk.agent.bootstrap

import android.content.Context
import com.zhangti.utalk.personal.database.PersonalDatabase
import com.zhangti.utalk.agent.tool.contacts.contactTools
import com.zhangti.utalk.agent.tool.email.EmailTools
import com.zhangti.utalk.agent.tool.places.placeTools
import com.zhangti.utalk.apps.didi.DidiApp
import com.zhangti.utalk.apps.host.AppWorkspace
import com.zhangti.utalk.apps.host.appTools
import com.zhangti.utalk.apps.maps.MapApp
import com.zhangti.utalk.map.AmapRoutePlanner
import com.zhangti.utalk.attention.attentionTools
import com.zhangti.utalk.attention.trigger.TimeTriggers
import com.zhangti.utalk.AppConfig
import com.zhangti.utalk.agent.context.AgentContextStore
import com.zhangti.utalk.agent.context.ToolAvailabilityContext
import com.zhangti.utalk.agent.context.ToolAvailabilitySource
import com.zhangti.utalk.agent.history.HistoryStore
import com.zhangti.utalk.agent.history.SearchHistoryTool
import com.zhangti.utalk.agent.tool.catalog.CatalogTool
import com.zhangti.utalk.agent.tool.catalog.ToolCatalog
import com.zhangti.utalk.agent.tool.catalog.ToolDomain
import com.zhangti.utalk.agent.tool.catalog.ToolMetadata
import com.zhangti.utalk.agent.tool.catalog.ToolRisk
import com.zhangti.utalk.agent.tool.discovery.SearchToolsTool
import com.zhangti.utalk.agent.tool.catalog.TravelToolExposurePolicy
import com.zhangti.utalk.location.AndroidCurrentLocationSource
import com.zhangti.utalk.agent.tool.local.CurrentLocationTool
import com.zhangti.utalk.agent.tool.local.CurrentTimeTool
import com.zhangti.utalk.location.LocationPermissionGate
import com.zhangti.utalk.agent.tool.local.PhotoCaptureSource
import com.zhangti.utalk.agent.tool.local.TakePhotoTool
import com.zhangti.utalk.agent.tool.mcp.McpServerConfig
import com.zhangti.utalk.agent.tool.mcp.McpToolProvider
import com.zhangti.utalk.agent.tool.model.NamespacedAgentTool
import com.zhangti.utalk.agent.tool.web.DeepSeekWebApi
import com.zhangti.utalk.agent.tool.web.DeepSeekWebFetchTool
import com.zhangti.utalk.agent.tool.web.DeepSeekWebSearchTool
import java.io.Closeable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

data class ToolLoadReport(
    val loadedTools: Int,
    val errors: List<String>,
)

/** 负责远程出行工具的加载、分类、命名空间和生命周期。 */
class TravelToolEnvironment private constructor(
    val catalog: ToolCatalog,
    val didi: DidiApp?,
    val workspace: AppWorkspace?,
    val personal: PersonalDatabase,
    val email: EmailTools?,
    private val providers: List<McpToolProvider>,
) : Closeable {
    override fun close() {
        workspace?.close()
        providers.forEach { runCatching { it.close() } }
    }

    companion object {
        suspend fun load(
            context: AgentContextStore,
            appContext: Context,
            locationPermissionGate: LocationPermissionGate,
            photoCaptureSource: PhotoCaptureSource,
            history: HistoryStore,
            scheduled: Boolean = false,
            sessionId: String? = null,
            configs: List<McpServerConfig> = AppConfig.instance.remoteMcpServers,
            onProgress: (String) -> Unit = {},
        ): Pair<TravelToolEnvironment, ToolLoadReport> = coroutineScope {
            val catalog = ToolCatalog()
            val specs = configs.mapNotNull(::specFor)
            val didi = specs.firstOrNull { it.domain == ToolDomain.RIDE }?.let { DidiApp.get(appContext, it.config) }
            val loaded = specs.map { spec ->
                async(Dispatchers.IO) {
                    onProgress("正在连接 ${spec.providerName}…")
                    val app = didi?.takeIf { spec.domain == ToolDomain.RIDE }
                    val provider = if (app == null) McpToolProvider(spec.config) else null
                    val result = runCatching { app?.load()?.map(app::observe) ?: requireNotNull(provider).loadTools() }
                    Triple(spec, provider, result)
                }
            }.awaitAll()

            val providers = mutableListOf<McpToolProvider>()
            val errors = mutableListOf<String>()
            loaded.forEach { (spec, provider, result) ->
                if (provider != null) providers += provider
                result.onSuccess { tools ->
                    val exposedTools = tools.filter { remote ->
                        TravelToolExposurePolicy.isVisible(spec.config.name, remote.definition.name) &&
                            (!scheduled || riskFor(spec.domain, remote.definition.name) == ToolRisk.READ_ONLY)
                    }
                    exposedTools.forEach { remote ->
                        val tool = NamespacedAgentTool(
                            namespace = spec.namespace,
                            delegate = remote,
                            descriptionSuffix = if (spec.domain == ToolDomain.RAIL) RAIL_READ_ONLY_NOTICE else null,
                        )
                        val originalName = remote.definition.name
                        val core = spec.domain == ToolDomain.MAP && originalName in CORE_MAP_TOOLS
                        catalog.register(
                            CatalogTool(
                                metadata = ToolMetadata(
                                    id = tool.definition.name,
                                    provider = spec.providerName,
                                    domain = spec.domain,
                                    summary = remote.definition.description.orEmpty(),
                                    risk = riskFor(spec.domain, originalName),
                                    keywords = keywordsFor(spec.domain, originalName),
                                    core = core,
                                ),
                                tool = tool,
                            )
                        )
                    }
                    onProgress("${spec.providerName}：已加载 ${exposedTools.size} 个工具")
                }.onFailure {
                    errors += "${spec.providerName}: ${it.message ?: "连接失败"}"
                    onProgress("${spec.providerName}：加载失败")
                }
            }

            val source = AndroidCurrentLocationSource(appContext, locationPermissionGate)
            val locationTool = CurrentLocationTool(source)
            val personal = PersonalDatabase.get(appContext)
            val places = personal.places
            contactTools(personal, readOnly = scheduled).forEach { tool ->
                val risk = if (tool.definition.name == "contact_search") ToolRisk.READ_ONLY else ToolRisk.AGENT_DECIDES
                catalog.register(CatalogTool(ToolMetadata(tool.definition.name, "UTalk", ToolDomain.SYSTEM,
                    tool.definition.description.orEmpty(), core = true, risk = risk), tool))
            }
            placeTools(places, readOnly = scheduled).forEach { tool ->
                val risk = if (tool.definition.name == "place_search") ToolRisk.READ_ONLY else ToolRisk.AGENT_DECIDES
                catalog.register(CatalogTool(ToolMetadata(tool.definition.name, "UTalk", ToolDomain.MAP,
                    tool.definition.description.orEmpty(), core = true, risk = risk), tool))
            }
            val workspace = if (scheduled) null else AppWorkspace(didi,
                MapApp(source, AmapRoutePlanner(appContext.applicationContext), places), personal.contacts)
            if (workspace != null) appTools(workspace).forEach { tool ->
                catalog.register(CatalogTool(
                    ToolMetadata(tool.definition.name, "UTalk", ToolDomain.SYSTEM,
                        tool.definition.description.orEmpty(), core = true, risk = ToolRisk.AGENT_DECIDES),
                    tool,
                ))
            }
            catalog.register(
                CatalogTool(
                    metadata = ToolMetadata(
                        id = CurrentLocationTool.ID,
                        provider = "device",
                        domain = ToolDomain.MAP,
                        summary = locationTool.definition.description.orEmpty(),
                        keywords = setOf("当前位置", "我的位置", "我在哪", "手机定位", "GPS"),
                        core = true,
                    ),
                    tool = locationTool,
                )
            )

            val timeTool = CurrentTimeTool()
            catalog.register(
                CatalogTool(
                    metadata = ToolMetadata(
                        id = CurrentTimeTool.ID,
                        provider = "device",
                        domain = ToolDomain.SYSTEM,
                        summary = timeTool.definition.description.orEmpty(),
                        keywords = setOf("时间", "日期", "星期", "几点", "几号"),
                        core = true,
                    ),
                    tool = timeTool,
                )
            )

            val photoTool = TakePhotoTool(photoCaptureSource)
            if (!scheduled) catalog.register(CatalogTool(
                metadata = ToolMetadata(
                    id = TakePhotoTool.ID,
                    provider = "device",
                    domain = ToolDomain.SYSTEM,
                    summary = photoTool.definition.description.orEmpty(),
                    core = true,
                ),
                tool = photoTool,
            ))

            val webApi = DeepSeekWebApi(
                apiKey = AppConfig.instance.deepseekApiKey,
                baseUrl = AppConfig.instance.deepseekBaseUrl,
            )
            val webTools = listOf(
                DeepSeekWebSearchTool(webApi) to setOf("网页搜索", "网络搜索", "实时信息", "新闻", "互联网"),
                DeepSeekWebFetchTool(webApi) to setOf("网页抓取", "读取网页", "Markdown", "网址"),
            )
            webTools.forEach { (tool, keywords) ->
                catalog.register(CatalogTool(
                    metadata = ToolMetadata(
                        id = tool.definition.name,
                        provider = "DeepSeek",
                        domain = ToolDomain.SYSTEM,
                        summary = tool.definition.description.orEmpty(),
                        keywords = keywords,
                        core = true,
                    ),
                    tool = tool,
                ))
            }

            if (!scheduled) attentionTools(didi, TimeTriggers.get(appContext), sessionId).forEach { tool ->
                catalog.register(CatalogTool(
                    ToolMetadata(tool.definition.name, "Attention", ToolDomain.SYSTEM,
                        tool.definition.description.orEmpty(), core = true, risk = ToolRisk.AGENT_DECIDES),
                    tool,
                ))
            }
            val email = if (scheduled) null else EmailTools(context)
            email?.tools?.forEach { tool ->
                catalog.register(CatalogTool(
                    ToolMetadata(tool.definition.name, "UTalk", ToolDomain.SYSTEM, tool.definition.description.orEmpty(),
                        core = true, risk = ToolRisk.AGENT_DECIDES), tool))
            }
            val searchTool = SearchToolsTool(catalog, context)
            catalog.register(
                CatalogTool(
                    metadata = ToolMetadata(
                        id = SearchToolsTool.ID,
                        provider = "local",
                        domain = ToolDomain.SYSTEM,
                        summary = searchTool.definition.description.orEmpty(),
                        core = true,
                    ),
                    tool = searchTool,
                )
            )
            val historyTool = SearchHistoryTool(history)
            catalog.register(CatalogTool(
                metadata = ToolMetadata(
                    id = SearchHistoryTool.ID,
                    provider = "local",
                    domain = ToolDomain.SYSTEM,
                    summary = historyTool.definition.description.orEmpty(),
                    keywords = setOf("历史对话", "聊天记录", "之前说过", "昨天聊过"),
                    core = true,
                ),
                tool = historyTool,
            ))
            catalog.coreToolIds().forEach {
                context.append(ToolAvailabilityContext(it, ToolAvailabilitySource.CORE))
            }
            val environment = TravelToolEnvironment(catalog, didi, workspace, personal, email, providers)
            environment to ToolLoadReport(catalog.all().size, errors)
        }

        private fun specFor(config: McpServerConfig): SourceSpec? = when (config.name) {
            "amap-maps" -> SourceSpec(config, "amap", "高德地图", ToolDomain.MAP)
            "VariFlight-Aviation" -> SourceSpec(config, "flight", "飞友航班", ToolDomain.FLIGHT)
            "DIDA-Hotel" -> SourceSpec(config, "hotel", "DIDA 酒店", ToolDomain.HOTEL)
            "DiDi-Ride" -> SourceSpec(config, "ride", "滴滴出行", ToolDomain.RIDE)
            "Caiyun-Weather" -> SourceSpec(config, "weather", "彩云天气", ToolDomain.WEATHER)
            "China-Railway-12306" -> SourceSpec(config, "rail", "12306 火车票", ToolDomain.RAIL)
            else -> null
        }

        private fun riskFor(domain: ToolDomain, name: String): ToolRisk = when {
            domain == ToolDomain.RIDE && name == "taxi_create_order" -> ToolRisk.EXPLICIT_RIDE_ORDER
            domain == ToolDomain.RIDE && name == "taxi_cancel_order" -> ToolRisk.AGENT_DECIDES
            else -> ToolRisk.READ_ONLY
        }

        private fun keywordsFor(domain: ToolDomain, name: String): Set<String> =
            domain.aliases + name.replace('_', ' ').replace('-', ' ').split(' ') + when {
                domain == ToolDomain.RAIL && name == "get-tickets" ->
                    setOf("直达车票", "余票查询", "车次查询", "查询火车票")
                domain == ToolDomain.RAIL && name == "get-interline-tickets" ->
                    setOf("中转车票", "换乘", "中转余票")
                domain == ToolDomain.RAIL && name == "get-train-route-stations" ->
                    setOf("经停站", "途经站", "列车路线", "车次经停")
                domain == ToolDomain.RAIL && name.contains("station") ->
                    setOf("火车站", "车站代码", "车站信息")
                else -> emptySet()
            }

        private val CORE_MAP_TOOLS = setOf(
            "maps_geo",
            "maps_regeocode",
            "maps_text_search",
            "maps_around_search",
            "maps_search_detail",
            "maps_distance",
            "maps_direction_driving",
            "maps_direction_walking",
            "maps_direction_bicycling",
            "maps_direction_transit_integrated",
        )

        private const val RAIL_READ_ONLY_NOTICE =
            "能力边界：本工具只提供只读查询，不能购票、预订、占座或下单；不要向用户承诺或主动询问是否代订火车票。"
    }
}

private data class SourceSpec(
    val config: McpServerConfig,
    val namespace: String,
    val providerName: String,
    val domain: ToolDomain,
)
