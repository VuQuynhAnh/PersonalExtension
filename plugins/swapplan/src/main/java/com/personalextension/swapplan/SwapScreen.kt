package com.personalextension.swapplan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personalextension.core.ui.SectionCard
import com.personalextension.swapplan.nav.NavContent
import kotlin.math.roundToInt

// Màn Chặng đổi pin: tab Lập chặng (SWP-UC01) có phần nhập gọn kiểu app bản đồ, kết quả là lộ trình dọc từ điểm đi
// tới điểm đến, mỗi lần đổi pin là một mốc, mỗi chặng có thanh pin ước từ đầu tới cuối chặng (SWP-UC01/BR-5); tab Chỉ
// đường lên đồng hồ (NAV-UC01).

@Composable
internal fun SwapScreen(a: MainActivity) {
    // Giữ ở đây để sang tab Chỉ đường rồi quay lại vẫn ở đúng chỗ đang xem
    val planScroll = rememberScrollState()
    var resultTop by remember { mutableIntStateOf(0) }
    // Lập chặng xong thì cuộn tới lộ trình; chờ một khung hình để lộ trình mới đã được đặt chỗ
    LaunchedEffect(a.planCount) {
        if (a.planCount == 0) return@LaunchedEffect
        withFrameNanos { }
        planScroll.animateScrollTo(resultTop)
    }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = a.tab) {
            Tab(selected = a.tab == MainActivity.TAB_PLAN, onClick = { a.tab = MainActivity.TAB_PLAN }, text = { Text("Lập chặng") })
            Tab(selected = a.tab == MainActivity.TAB_NAV, onClick = { a.tab = MainActivity.TAB_NAV }, text = { Text("Chỉ đường") })
        }
        if (a.tab == MainActivity.TAB_NAV) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
                NavContent(a.nav)
            }
        } else {
            PlanTab(a, planScroll) { resultTop = it }
        }
    }
}

@Composable
private fun PlanTab(a: MainActivity, scroll: ScrollState, onResultTop: (Int) -> Unit) {
    val busy = a.busy
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Chặng đổi pin", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "Biết trước khoảng nào trên đường phải đổi pin, xem tủ còn pin quanh đó trong VinFast E-Scooter, rồi dẫn đường bằng Google Maps với chỉ dẫn rẽ trên đồng hồ.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TripInputCard(a, busy == null)
        BatteryCard(a)
        Button(onClick = { a.plan() }, enabled = a.canPlan(), modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Lập chặng", style = MaterialTheme.typography.titleMedium)
        }
        if (busy != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(busy)
            }
        }
        a.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        a.trip?.let { trip ->
            Box(Modifier.onGloballyPositioned { onResultTop(it.positionInParent().y.roundToInt()) }) { RouteCard(a, trip) }
        }
        Text(
            "Dữ liệu bản đồ © OpenStreetMap. Tìm nơi bằng Photon của komoot, tìm đường xe máy bằng Valhalla trên máy chủ của FOSSGIS.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { a.openFixTheMap() }) { Text("Báo lỗi bản đồ") }
    }
}

/** Điểm đi, điểm đến xếp chồng như app bản đồ, nút ⇅ bên phải để đảo (SWP-UC01/BR-1). */
@Composable
private fun TripInputCard(a: MainActivity, enabled: Boolean) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                EndpointInput(a, Endpoint.FROM, enabled)
                HorizontalDivider(Modifier.padding(start = 28.dp))
                EndpointInput(a, Endpoint.TO, enabled)
            }
            IconButton(onClick = { a.swapEndpoints() }, enabled = enabled) {
                Text("⇅", style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun EndpointInput(a: MainActivity, e: Endpoint, enabled: Boolean) {
    val focus = LocalFocusManager.current
    val place = a.place(e)
    val name = if (e == Endpoint.FROM) "Điểm đi" else "Điểm đến"
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EndpointDot(e)
            Spacer(Modifier.width(16.dp))
            if (place != null) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(place.label, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                TextButton(onClick = { a.clearPlace(e) }, enabled = enabled) { Text("Đổi") }
            } else {
                val search = {
                    focus.clearFocus()
                    a.search(e)
                }
                val searching = e in a.searching
                OutlinedTextField(
                    value = a.query(e),
                    onValueChange = { a.setQuery(e, it) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("$name: tên nơi, địa chỉ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    trailingIcon = {
                        if (searching) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            TextButton(onClick = search, enabled = enabled && a.query(e).isNotBlank()) { Text("Tìm") }
                        }
                    },
                )
            }
        }
        if (place == null && e == Endpoint.FROM) {
            AssistChip(
                onClick = { a.useCurrentLocation() },
                label = { Text("Dùng vị trí hiện tại") },
                enabled = enabled,
                modifier = Modifier.padding(start = 28.dp),
            )
        }
        val results = a.results(e)
        if (place == null && results.isNotEmpty()) {
            Column(Modifier.padding(start = 28.dp)) {
                Text("Chọn một nơi", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                for (p in results) {
                    Text(
                        p.label,
                        Modifier.fillMaxWidth().clickable { a.pick(e, p) }.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

/** Chấm của điểm đi (tròn đặc) và điểm đến (vòng tròn đỏ), giống app bản đồ. */
@Composable
private fun EndpointDot(e: Endpoint) {
    if (e == Endpoint.FROM) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
    } else {
        Box(Modifier.size(12.dp).border(3.dp, MaterialTheme.colorScheme.error, CircleShape))
    }
}

/**
 * Pin hiện tại bằng thanh trượt; tầm đi và ngưỡng đổi ít khi đổi nên chỉ hiện một dòng, bấm Sửa mới mở ô nhập
 * (SWP-UC01/BR-2). Ô đang sai thì không đóng được.
 */
@Composable
private fun BatteryCard(a: MainActivity) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Pin hiện tại", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${a.battery} %", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        Slider(value = a.battery.toFloat(), onValueChange = { a.battery = it.roundToInt() }, valueRange = 0f..100f)
        HorizontalDivider()
        val rangeError = SwapPlanner.rangeError(a.rangeText.toIntOrNull())
        val swapAtError = SwapPlanner.swapAtError(a.swapAtText.toIntOrNull())
        if (!a.editingParams && rangeError == null && swapAtError == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Tầm đi ${a.rangeText} km · Đổi khi còn ${a.swapAtText} %",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { a.editingParams = true }) { Text("Sửa") }
            }
        } else {
            NumberField("Tầm đi khi pin đầy (km)", a.rangeText, rangeError) { a.setParam(MainActivity.FIELD_RANGE, it) }
            NumberField("Đổi khi còn (%)", a.swapAtText, swapAtError) { a.setParam(MainActivity.FIELD_SWAP_AT, it) }
            Text(
                "Tầm đi đặt theo xe của bạn (một hay hai pin, chở nặng). Đổi khi còn càng cao thì càng an toàn.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { a.editingParams = false }, enabled = rangeError == null && swapAtError == null) { Text("Xong") }
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, error: String?, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = if (error != null) {
            { Text(error) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
    )
}

/** Loại mốc trên lộ trình dọc. */
private enum class Node { START, SWAP, END }

/** Lộ trình dọc: điểm đi → (chặng → lần đổi)… → chặng cuối → điểm đến (SWP-UC01/BR-5). */
@Composable
private fun RouteCard(a: MainActivity, trip: Trip) {
    val legs = SwapPlanner.legs(trip.totalKm, trip.params, trip.stops.map { it.stop })
    SectionCard {
        val km = trip.totalKm.roundToInt()
        Text(
            if (trip.stops.isEmpty()) "$km km · không cần đổi pin" else "$km km · đổi pin ${trip.stops.size} lần",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "Tầm đi ${trip.params.fullRangeKm} km · Đổi khi còn ${trip.params.swapAtPercent} %",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column {
            TimelineRow(Node.START, lineAbove = false, lineBelow = true) {
                PlaceLine(trip.from.label, "${trip.params.batteryPercent} %")
            }
            legs.forEachIndexed { i, leg ->
                if (leg.lengthKm > 0.0) LegRow(leg)
                trip.stops.getOrNull(i)?.let { StopRow(a, it) }
            }
            TimelineRow(Node.END, lineAbove = true, lineBelow = false) {
                PlaceLine(trip.to.label, "còn ~${trip.arrivePercent} %")
                FilledTonalButton(onClick = { a.navigate(trip.to.point) }) { Text("Dẫn đường tới điểm đến") }
            }
        }
        Text(
            "Số km chỉ ước theo quãng đường: chở nặng, lên dốc thì tầm đi ngắn hơn. Khi sắp tới, mở E-Scooter xem tủ nào còn pin.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlaceLine(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(8.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

/** Một chặng: thanh pin (phần nhạt là pin dùng hết trên chặng, phần đậm là pin còn lại), số km, pin đầu → cuối. */
@Composable
private fun LegRow(leg: SwapLeg) {
    TimelineRow(null, lineAbove = true, lineBelow = true) {
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BatteryBar(leg.startPercent, leg.endPercent, Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Text("${leg.lengthKm.roundToInt()} km", style = MaterialTheme.typography.labelLarge)
        }
        Text(
            "Pin ${leg.startPercent} % → ${leg.endPercent} %",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StopRow(a: MainActivity, s: TripStop) {
    TimelineRow(Node.SWAP, lineAbove = true, lineBelow = true) {
        val km = SwapPlanner.kmText(s.stop.km)
        Text(
            if (s.stop.km <= 0.0) "Lần ${s.stop.index} · đổi ngay gần điểm đi" else "Lần ${s.stop.index} · đổi trước km $km",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(s.placeName ?: OsmJson.coordinateLabel(s.point), style = MaterialTheme.typography.bodyMedium)
        if (s.stop.km > 0.0) {
            Text(
                "Tìm tủ từ km ${SwapPlanner.kmText(s.stop.searchFromKm)} tới km $km",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Ba nút không vừa một dòng trên màn hẹp: dòng tự xuống
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { a.navigate(s.point) }) { Text("Dẫn đường") }
            FilledTonalButton(onClick = { a.openMap(s) }) { Text("Bản đồ") }
            FilledTonalButton(onClick = { a.openEScooter() }) { Text("E-Scooter") }
        }
    }
}

/**
 * Một dòng của lộ trình: cột trái là đường dọc nối các mốc (có chấm nếu là mốc), cột phải là nội dung. Đường dọc cao
 * bằng nội dung nhờ đo chiều cao nhỏ nhất của dòng.
 */
@Composable
private fun TimelineRow(node: Node?, lineAbove: Boolean, lineBelow: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.width(28.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (node == null) {
                Box(Modifier.width(2.dp).fillMaxHeight().background(line))
            } else {
                Box(Modifier.width(2.dp).height(if (node == Node.SWAP) 2.dp else 6.dp).background(if (lineAbove) line else Color.Transparent))
                NodeDot(node)
                Box(Modifier.width(2.dp).weight(1f).background(if (lineBelow) line else Color.Transparent))
            }
        }
        Column(
            Modifier.weight(1f).padding(start = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

@Composable
private fun NodeDot(node: Node) {
    when (node) {
        Node.START -> Box(Modifier.size(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        Node.END -> Box(Modifier.size(14.dp).border(3.dp, MaterialTheme.colorScheme.error, CircleShape))
        Node.SWAP -> Box(
            Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text("⚡", fontSize = 12.sp, color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
}

@Composable
private fun BatteryBar(startPercent: Int, endPercent: Int, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Box(modifier.height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(startPercent.coerceIn(0, 100) / 100f).background(color.copy(alpha = 0.3f)))
        Box(Modifier.fillMaxHeight().fillMaxWidth(endPercent.coerceIn(0, 100) / 100f).background(color))
    }
}
