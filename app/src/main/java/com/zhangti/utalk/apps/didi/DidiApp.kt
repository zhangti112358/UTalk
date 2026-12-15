package com.zhangti.utalk.apps.didi

import android.content.Context
import com.zhangti.utalk.agent.tool.AgentTool
import com.zhangti.utalk.agent.tool.mcp.McpServerConfig
import com.zhangti.utalk.agent.tool.mcp.McpToolProvider
import com.zhangti.utalk.apps.AgentApp
import com.zhangti.utalk.attention.*
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest

/** 一个滴滴环境和账号对应一个实例。工具与跟踪器共享连接、限速器和订单状态。 */
class DidiApp private constructor(context: Context, private val config: McpServerConfig) : AgentApp<Ride?> {
    private val account = MessageDigest.getInstance("SHA-256").digest(config.url.toByteArray())
        .joinToString("") { "%02x".format(it) }
    private val prefs = context.getSharedPreferences("ride_$account", Context.MODE_PRIVATE)
    val attention = AttentionService(prefs)
    private val current = MutableStateFlow(prefs.getString("order", null)?.let {
        val lat = prefs.getString("lat", null)?.toDoubleOrNull()
        val lng = prefs.getString("lng", null)?.toDoubleOrNull()
        val endLat = prefs.getString("endLat", null)?.toDoubleOrNull()
        val endLng = prefs.getString("endLng", null)?.toDoubleOrNull()
        Ride(it, prefs.getString("pickup", "").orEmpty(), prefs.getString("destination", "").orEmpty(),
            end = if (endLat != null && endLng != null) Point(endLat, endLng) else null,
            start = if (lat != null && lng != null) Point(lat, lng) else null, stale = true)
    })
    override val state = current.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connection = Mutex()
    private val refresh = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
    fun refreshOrder() { refresh.trySend(Unit) }
    private var provider: McpToolProvider? = null
    @Volatile private var tools = emptyMap<String, AgentTool>()
    private var revision = 0L
    private var tracker: Job? = null
    @Volatile var expanded = false
    @Volatile var visible = false

    init {
        current.value?.let { track(it.id) }
    }

    suspend fun load(): List<AgentTool> = connection.withLock {
        if (tools.isEmpty()) {
            val client = McpToolProvider(config)
            try {
                tools = client.loadTools().associateBy { it.definition.name }
                provider = client
            } catch (error: Throwable) {
                client.close()
                throw error
            }
        }
        tools.values.toList()
    }

    // 远端空闲断开后只重试只读查询。下单、取消的结果可能已生效，绝不能重发。
    private suspend fun invoke(name: String, args: Map<String, Any?>): CallToolResult {
        val tool = load().first { it.definition.name == name }
        try {
            return tool.call(args)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            connection.withLock {
                if (tools[name] === tool) {
                    provider?.close()
                    tools = emptyMap()
                }
            }
            if (name != "taxi_query_order" && name != "taxi_get_driver_location") throw error
            return load().first { it.definition.name == name }.call(args)
        }
    }

    /** 仅展开卡片时调用。独立更新坐标，不能覆盖刚刚变更的订单阶段。 */
    suspend fun refreshDriver(id: String) {
        val plate = state.value?.plate
        val point = withContext(Dispatchers.IO) {
            runCatching {
                val result = invoke("taxi_get_driver_location", mapOf("order_id" to id))
                if (result.isError == true) null else RideResult(result).driverPoint()
            }.getOrNull()
        }
        currentCoroutineContext().ensureActive()
        synchronized(this) {
            val ride = current.value ?: return
            if (ride.id == id && ride.plate == plate && !ride.stale && ride.stage in listOf(Stage.PICKUP, Stage.ARRIVED)) {
                current.value = ride.copy(driver = point, driverAt = if (point == null) 0 else System.currentTimeMillis())
            }
        }
    }

    override fun observe(tool: AgentTool) = object : AgentTool by tool {
        override suspend fun call(arguments: Map<String, Any?>): CallToolResult {
            // 断线重连后，工具目录中的旧包装器仍应使用最新 MCP 连接。
            val result = invoke(definition.name, arguments)
            if (result.isError != true && scope.isActive) {
                val data = RideResult(result)
                val id = data.orderId ?: arguments["order_id"]?.toString()
                synchronized(this@DidiApp) {
                    when (definition.name) {
                        "taxi_create_order" -> if (id != null) begin(data.created(id))
                        "taxi_query_order" -> if (id != null) {
                            if (current.value == null) data.update(data.created(id))?.let(::begin)
                            else if (current.value?.id == id) data.update(requireNotNull(current.value))?.let(::publish)
                        }
                        "taxi_cancel_order" -> if (data.cancelled && current.value?.id == id) finish()
                    }
                }
            }
            return result
        }
    }

    private fun begin(ride: Ride) {
        if (ride.stage == Stage.ENDED || current.value?.id == ride.id) return
        attention.clear()
        saveStops(ride)
        revision++
        current.value = ride
        track(ride.id)
    }

    private fun saveStops(ride: Ride) {
        prefs.edit().putString("order", ride.id).putString("pickup", ride.pickup)
            .putString("destination", ride.destination)
            .putString("lat", ride.start?.lat?.toString())
            .putString("lng", ride.start?.lng?.toString())
            .putString("endLat", ride.end?.lat?.toString())
            .putString("endLng", ride.end?.lng?.toString()).apply()
    }

    private fun finish() {
        revision++
        tracker?.cancel()
        attention.clear()
        current.value = null
        prefs.edit().clear().apply()
    }

    private fun track(id: String) {
        tracker?.cancel()
        tracker = scope.launch {
            val args = mapOf("order_id" to id)
            var failures = 0
            while (isActive) {
                // 只比较订单刷新代次，绘图时更新司机坐标不影响在途订单查询。
                val requestRevision = synchronized(this@DidiApp) { revision }
                val previous = state.value ?: break
                try {
                    val response = invoke("taxi_query_order", args)
                    ensureActive()
                    synchronized(this@DidiApp) {
                        if (revision != requestRevision) return@synchronized
                        check(response.isError != true)
                        applyQuery(RideResult(response))
                    }
                    failures = 0
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    failures++
                    synchronized(this@DidiApp) {
                        if (revision == requestRevision) {
                            current.value = previous.copy(stale = true, eta = null, driver = null)
                            attention.evaluate(emptyList(), "")
                        }
                    }
                    android.util.Log.w("UTalkRide", "订单刷新失败 $failures 次：${error.javaClass.simpleName}")
                }
                val interval = when {
                    failures > 0 -> minOf(60_000L, failures * 10_000L)
                    state.value?.stage == Stage.RIDING -> 60_000L
                    state.value?.stage == Stage.PICKUP && (expanded && visible || attention.rules.value.isNotEmpty()) -> 10_000L
                    else -> 30_000L
                }
                withTimeoutOrNull(interval) { refresh.receive() }
            }
        }
    }

    private fun applyQuery(data: RideResult) {
        val ride = data.update(current.value ?: return) ?: error("无法识别订单状态")
        publish(ride)
    }

    private fun publish(ride: Ride) {
        if (ride.stage == Stage.ENDED) return finish()
        revision++
        val old = current.value
        if (old?.start != ride.start || old?.end != ride.end || old?.pickup != ride.pickup ||
            old?.destination != ride.destination) saveStops(ride)
        current.value = ride
        evaluate(ride)
    }

    private fun evaluate(ride: Ride) {
        if (ride.stage == Stage.RIDING) return attention.clear()
        if (ride.stage == Stage.ARRIVED) attention.expire("assigned")
        val facts = when (ride.stage) {
            Stage.PICKUP -> listOf(Observation(ride.id, "assigned"), Observation(ride.id, "pickup_eta", ride.eta))
            Stage.ARRIVED -> listOf(Observation(ride.id, "arrived"))
            else -> emptyList()
        }
        attention.evaluate(facts, ride.title)
    }

    @Synchronized
    fun register(event: String, minutes: Int?): String {
        val ride = requireNotNull(current.value) { "当前没有跟踪中的订单，请先查询订单" }
        require(ride.stage == Stage.MATCHING || ride.stage == Stage.PICKUP) { "已过接驾阶段" }
        require(event != "assigned" || ride.stage == Stage.MATCHING) { "司机已接单" }
        val rule = Rule(ride.id, event, minutes)
        attention.put(rule)
        if (!ride.stale) evaluate(ride)
        return "已设置：${rule.description}提醒一次"
    }

    @Synchronized
    fun cancelReminders() = attention.clear()

    @Synchronized
    fun consume(reminder: Reminder): Boolean = attention.consume(reminder)

    override fun summary(): String? = state.value?.let {
        "滴滴订单数据（仅供参考）：${it.id}，${it.pickup} → ${it.destination}，${it.title}，${it.car} ${it.plate}。" +
            "已设置提醒：${attention.rules.value.joinToString { rule -> rule.description }.ifEmpty { "无" }}"
    }

    companion object {
        private var instance: DidiApp? = null

        @Synchronized
        fun active(): DidiApp? = instance

        @Synchronized
        fun get(context: Context, config: McpServerConfig): DidiApp {
            val existing = instance
            if (existing?.config == config) return existing
            existing?.scope?.cancel()
            existing?.provider?.let { client -> Thread { client.close() }.start() }
            return DidiApp(context.applicationContext, config).also { instance = it }
        }
    }
}
